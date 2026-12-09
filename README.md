# 异步导出 Excel

一个可运行的 Java 脚手架：提交公司员工导出后立刻返回任务号，导出在自己的线程池里分页进行，边查边写入 Excel，并用已处理行数除以总行数更新进度。数据库里只有一张员工表，任务状态放在进程内存中。

## 技术栈

- Java 8（`pom.xml` 里 `java.version` 为 1.8）
- Spring Boot 2.7.18
- Maven
- MyBatis-Plus 3.5.7
- MySQL 8（5.7 也可以）
- EasyExcel 3.3.4

用 JDK 8 编译最合适。更高版本的 JDK 只要还能指定 `--release 8` / source 1.8，也可以编译这份代码。

## 四层结构

依赖只向内：`interfaces → application → domain`。`infrastructure` 实现 domain 的接口，控制器和 Mapper 不能绕过中间层。

```
com.example.excelexport
├── interfaces                 用户接口层
│   ├── rest                   提交、查进度、下载
│   ├── dto                    请求体和响应体
│   ├── assembler
│   └── advice                 把领域异常转成 404 / 409 / 400
├── application                应用层
│   ├── service                ExportApplicationService：建任务、发布事件、查进度、取下载文件
│   ├── event                  ExportRequestedEvent
│   ├── listener               ExportRequestedListener：@Async 监听
│   └── export                 员工导出插件、处理器注册表
├── domain                     领域层
│   ├── employee               员工、查询参数、导出行、仓储接口
│   ├── task                   任务、状态、任务仓储接口
│   ├── export                 通用分页导出引擎、进度计算、Excel 写出端口
│   └── storage                FileStorage 上传端口
└── infrastructure             基础设施层
    ├── config                 @EnableAsync、线程池、MyBatis-Plus 分页插件、引擎装配
    ├── persistence            DO、Mapper、仓储实现
    ├── task                   内存任务表
    ├── excel                  EasyExcel 流式写出
    └── storage                本地保存，以及 OSS 伪代码
```

启动类 `ExcelExportApplication` 在根包，只负责启动和扫描 Mapper 包名。

可复用导出的核心在 domain：

| 类 | 作用 |
| --- | --- |
| `PagedExportHandler<Q, R>` | 一种导出要提供的查询参数类型、行类型和分页查询 |
| `StreamingExcelExporter` | 共用的分页循环、进度、写文件、成功或失败 |
| `ExportProgress` | `已处理行数 * 100 / 总行数` |
| `ExcelDocumentWriter` | 按页追加的写出端口，EasyExcel 实现在基础设施层 |
| `FileStorage` | 保存（上传）端口 |

员工导出只是其中一种实现：`EmployeeExportQuery`、`EmployeeExcelRow`、`EmployeePagedExportHandler`。

## 新增一种导出

不需要再写线程池、任务号、内存状态、进度、分页循环、EasyExcel 写出、本地保存或下载。进度查询和下载已经是通用接口。

1. 定义查询参数类型，字段就是这种导出的筛选条件。员工的例子是 `domain/employee/EmployeeExportQuery.java`。
2. 定义导出行类型，用 `@ExcelProperty` 写上列表头。员工的例子是 `domain/employee/EmployeeExcelRow.java`。
3. 写一个 `PagedExportHandler<新查询, 新行>`，只实现 `count` 和 `fetchPage`。`fetchPage` 每次只查一页并返回新列表，不要把全表放进字段。员工的例子是 `application/export/EmployeePagedExportHandler.java`。把它标成 `@Component`，启动时 `ExportHandlerRegistry` 会按 `code()` 收进去。
4. 在用户接口层加一个提交接口，把查询参数交给 `ExportApplicationService.submit(code, query)`。员工的例子是 `POST /api/employees/exports`。

如果新导出要读别的数据，再在 domain 加仓储接口、在 infrastructure 实现。本脚手架的库里只有 `company_employee`，员工导出已经接好了。

示意（不要把下面这段当成已经存在的类）：

```java
@Component
public class OrderPagedExportHandler implements PagedExportHandler<OrderExportQuery, OrderExcelRow> {
    public String code() { return "order"; }
    public long count(OrderExportQuery query) { /* 按条件计数 */ }
    public List<OrderExcelRow> fetchPage(OrderExportQuery query, int pageNo, int pageSize) {
        /* 只查这一页，转成导出行后返回 */
    }
}
```

提交时：

```java
exportApplicationService.submit("order", query);
```

之后仍然用 `GET /api/exports/{taskId}` 看进度，用 `GET /api/exports/{taskId}/download` 下载。

## 异步是怎么跑起来的

应用服务不调用 `executor.execute`，也不使用 Spring Boot 自带的 `applicationTaskExecutor`。

1. `POST /api/employees/exports` 进入 `EmployeeExportController`。
2. 控制器把请求体转成 `EmployeeExportQuery`。
3. `ExportApplicationService.submit` 生成任务号，状态记为 `QUEUED`，放进内存，然后：

   `applicationEventPublisher.publishEvent(new ExportRequestedEvent(...))`

4. `ExportRequestedListener.onExportRequested` 同时标了 `@EventListener` 和 `@Async("exportTaskExecutor")`。`@EnableAsync` 在 `infrastructure/config/ExportAsyncConfig.java`。
5. 该方法跑在名为 `exportTaskExecutor` 的 `ThreadPoolTaskExecutor` 上。线程名前缀默认是 `excel-export-`。
6. 监听器按事件里的导出编码找到 `PagedExportHandler`，调用 `StreamingExcelExporter`。
7. 引擎把状态改为 `RUNNING`，分页写出，最后改为 `SUCCESS` 或 `FAILED`。

线程池和 `@EnableAsync` 在 `ExportAsyncConfig`。`ExportAsyncConfigurer` 把同一个 Bean 设成 `@Async` 的默认执行器，避免落到 `SimpleAsyncTaskExecutor`。核心线程数、最大线程数、队列容量、线程名前缀都在 `application.yml` 的 `export.executor` 下。队列满了使用 `AbortPolicy`，提交接口会把任务标成 `FAILED`，错误信息是线程池已满。

不要改成 `@TransactionalEventListener`。任务不在数据库事务里，没有事务时那种监听不会执行。

`@Async` 依赖 Spring 代理。监听方法必须是 public，并由容器从外部调用。不要在同一个类里面直接调用 `onExportRequested`。

## 进度和内存

总行数来自一次 `count`。然后按 `export.page-size`（默认 20）循环：

1. 查询这一页。
2. 把这一页交给已经打开的 EasyExcel `ExcelWriter` 追加。
3. 进度设为 `(int) (已处理行数 * 100 / 总行数)`。
4. 这一页的列表只存在循环局部变量里，下一页会替换它，不会累积成全量列表。

种子数据是 60 行、每页 20 行时，日志里会出现：

- 写完 20 行：33%
- 写完 40 行：66%
- 写完 60 行：100%

文件关闭并且 `FileStorage.complete` 成功之后，状态变为 `SUCCESS`，进度保持 100。总行数为 0 时不除零，写出只有表头的文件并直接成功。

下载只看状态是不是 `SUCCESS`，不看进度是不是已经到了 100。写出最后一页时进度可能已经是 100，但状态仍是 `RUNNING`，这时下载会返回 409。

EasyExcel 使用默认的 SXSSF 流式工作簿，没有打开 `inMemory(true)`。MyBatis-Plus 必须装分页插件（`MybatisPlusConfig`），否则 `selectPage` 会忽略页大小并把整表查出来。

60 行数据很快就会跑完。若轮询时已经是 `SUCCESS`，看应用日志里的 `导出进度` 仍能对上上面的百分比。把 `export.page-size` 改小可以让档位更多。

## 任务状态只在内存中

任务号、状态、进度百分比、文件路径、错误信息、创建时间都在 `InMemoryExportTaskRepository` 的 `ConcurrentHashMap` 里。

这是限制，不是疏漏：库里只允许 `company_employee` 这一张表，所以没有导出任务表，也没有消息队列。进程重启、崩溃或部署多个实例之后，旧任务号会查不到，已经生成的 xlsx 还在磁盘上，但没有任务记录指向它们。不要把这套内存实现直接用于多实例生产环境。

## 文件放在哪，上传接口在哪

生成的文件目录由 `export.file-dir` 决定，默认是进程工作目录下的 `./data/export`，启动时会创建。

`domain/storage/FileStorage.java` 是保存端口：

- `allocate` 准备本地路径，导出引擎按页写入
- `complete` 在文件写完后完成“上传”，并把返回值记到任务上
- `resolve` / `deleteQuietly` 用于下载和失败清理

现在生效的是 `infrastructure/storage/LocalFileStorage.java`。它的 `complete` 不上传，文件留在本地，任务里记绝对路径。

阿里云 OSS 只写了注释掉的伪代码，没有 SDK，也不是 Spring Bean：

`src/main/java/com/example/excelexport/infrastructure/storage/AliyunOssFileStoragePseudoCode.java`

那个类不能当真实集成用。以后要上传，另写一个 `FileStorage` 实现并只注册那一个 Bean。伪代码里的下载方式也会变成按对象键签发 URL，而不是打开本地路径。

## 准备数据库

安装 MySQL 后执行（脚本是 UTF-8）：

```bash
mysql -uroot -p --default-character-set=utf8mb4 < sql/schema.sql
mysql -uroot -p --default-character-set=utf8mb4 < sql/seed.sql
```

`sql/schema.sql` 会创建库 `excel_export` 和表 `company_employee`。重复执行会删表重建。

`sql/seed.sql` 插入 60 名员工，覆盖研发、产品、人事、财务、市场、运营，含在职和离职。重复执行会先清空再插入。

### 员工表字段

| 列 | 含义 |
| --- | --- |
| id | 主键 |
| employee_no | 工号，唯一 |
| name | 姓名 |
| gender | 性别：1 男，2 女 |
| department | 部门 |
| position | 职位 |
| phone | 手机号 |
| email | 邮箱 |
| hire_date | 入职日期 |
| salary | 月薪（元） |
| status | 状态：1 在职，0 离职 |
| address | 联系地址 |
| remark | 备注 |
| created_time | 创建时间 |
| updated_time | 更新时间 |

## 配置并启动

编辑 `src/main/resources/application.yml`：

```yaml
spring:
  datasource:
    url: jdbc:mysql://127.0.0.1:3306/excel_export?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true
    username: root
    password: root

export:
  file-dir: ./data/export
  page-size: 20
  executor:
    core-pool-size: 2
    max-pool-size: 4
    queue-capacity: 100
    thread-name-prefix: excel-export-
```

把用户名和密码改成你自己的。`core-pool-size` 不能大于 `max-pool-size`，`page-size` 必须大于 0。

```bash
mvn spring-boot:run
```

或先打包再运行：

```bash
mvn -q -DskipTests package
java -jar target/async-excel-export-1.0.0.jar
```

默认端口 8080。数据库连不上时应用起不来；导出过程中查询失败会把该任务标成 `FAILED`，错误信息写在任务上。

## 三个接口

### 1. 提交导出

立刻返回任务号，不等待文件生成。请求体可以省略，也可以只填要筛选的字段。

```bash
curl -s -X POST http://localhost:8080/api/employees/exports \
  -H 'Content-Type: application/json' \
  -d '{"department":"研发部","status":1}'
```

导出全部：

```bash
curl -s -X POST http://localhost:8080/api/employees/exports \
  -H 'Content-Type: application/json' \
  -d '{}'
```

响应示例：

```json
{
  "taskId": "6f1c5b2e-1a2b-4c3d-9e8f-112233445566",
  "exportCode": "company-employee",
  "status": "QUEUED",
  "progressPercent": 0,
  "filePath": null,
  "errorMessage": null,
  "createdTime": "2026-12-09 21:30:00"
}
```

可筛字段：`name`（姓名模糊）、`department`、`position`、`gender`（1 男 / 2 女）、`status`（1 在职 / 0 离职）。

### 2. 查询进度

```bash
curl -s http://localhost:8080/api/exports/6f1c5b2e-1a2b-4c3d-9e8f-112233445566
```

`status` 为 `QUEUED`、`RUNNING`、`SUCCESS`、`FAILED` 之一。`progressPercent` 是 0 到 100 的整数。失败时看 `errorMessage`。任务号不存在返回 404：

```json
{"message":"导出任务不存在: missing"}
```

### 3. 下载

仅当状态为 `SUCCESS`：

```bash
curl -fL -o company-employee.xlsx \
  http://localhost:8080/api/exports/6f1c5b2e-1a2b-4c3d-9e8f-112233445566/download
```

还在排队或执行中返回 409，例如 `任务尚未成功: {taskId}，当前状态: RUNNING`。文件被删掉返回 404。

工作表名是「公司员工」。列与员工表一致，性别和状态在表格里写成「男 / 女」「在职 / 离职」。

## 构建

```bash
mvn -q -DskipTests package
mvn -q test
```

单元测试不连接 MySQL。它们覆盖进度公式、分页写出时不累积全量、事件提交后任务仍是排队、自定义线程池上的 `@Async`、EasyExcel 多页追加，以及四层依赖方向。
