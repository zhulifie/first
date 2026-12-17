# 异步导出 Excel

一个可运行的 Java 脚手架：注册/登录拿到 JWT 后提交公司员工导出，立刻返回任务号，导出在自己的线程池里分页进行，边查边写入 Excel，并用已处理行数除以总行数更新进度。用户和导出任务都落在数据库表里（`app_user`、`export_task`），只能查询和下载自己的任务；文件本身仍保存在本机目录。

## 技术栈

- Java 8（`pom.xml` 里 `java.version` 为 1.8）
- Spring Boot 2.7.18
- Maven
- MyBatis-Plus 3.5.7
- MySQL 8（5.7 也可以）
- EasyExcel 3.3.4
- Spring Security + JWT（HS256，无状态）

用 JDK 8 编译最合适。更高版本的 JDK 只要还能指定 `--release 8` / source 1.8，也可以编译这份代码。

## 四层结构

依赖只向内：`interfaces → application → domain`。`infrastructure` 实现 domain 的接口，控制器和 Mapper 不能绕过中间层。

```
com.example.excelexport
├── interfaces                 用户接口层
│   ├── rest                   提交、查进度、下载
│   ├── dto                    请求体和响应体
│   ├── assembler
│   └── advice                 把领域异常转成 401 / 404 / 409 / 400
├── application                应用层
│   ├── service                ExportApplicationService：建任务、发布事件、查进度、取下载文件
│   ├── event                  ExportRequestedEvent
│   ├── listener               ExportRequestedListener：@Async 监听
│   └── export                 员工导出插件、多 sheet / 统计报表导出示例、处理器注册表、按场景登记的 ExportDefinitionRegistry
├── domain                     领域层
│   ├── auth                   用户、当前登录用户、用户仓储接口
│   ├── employee               员工、查询参数、导出行、仓储接口
│   ├── report                 部门统计结果、报表导出行、统计仓储接口
│   ├── task                   任务、状态、任务仓储接口
│   ├── export                 三个导出公共方法（单 sheet / 多 sheet / 统计报表）、进度计算、Excel 写出端口
│   └── storage                FileStorage 上传端口
└── infrastructure             基础设施层
    ├── config                 @EnableAsync、线程池、MyBatis-Plus 分页插件、引擎装配
    ├── persistence            DO、Mapper、仓储实现
    ├── security               Spring Security 配置、JWT 签发/校验过滤器
    ├── excel                  EasyExcel 流式写出
    └── storage                本地保存，以及 OSS 伪代码
```

启动类 `ExcelExportApplication` 在根包，只负责启动和扫描 Mapper 包名。

可复用导出的核心在 domain：

| 类 | 作用 |
| --- | --- |
| `PagedExportHandler<Q, R>` | 一种导出要提供的查询参数类型、行类型和分页查询 |
| `StreamingExcelExporter` | 场景一：单 sheet 明细导出的分页循环、进度、写文件、成功或失败 |
| `MultiSheetStreamingExcelExporter` | 场景二：多 sheet 导出，每个 sheet 各自 count、算总页数、分页写入 |
| `StatisticsReportExcelExporter` | 场景三：统计报表导出，按分组后的行数分页 |
| `ExportProgress` | `已处理行数 * 100 / 总行数` |
| `ExcelDocumentWriter` | 按页追加的写出端口，EasyExcel 实现在基础设施层 |
| `FileStorage` | 保存（上传）端口 |

员工导出只是其中一种实现：`EmployeeExportQuery`、`EmployeeExcelRow`、`EmployeePagedExportHandler`。

## 新增一种导出

不需要再写线程池、任务号、任务落表、进度、分页循环、EasyExcel 写出、本地保存或下载。进度查询和下载已经是通用接口，且已带鉴权和归属校验。

1. 定义查询参数类型，字段就是这种导出的筛选条件。员工的例子是 `domain/employee/EmployeeExportQuery.java`。
2. 定义导出行类型，用 `@ExcelProperty` 写上列表头。员工的例子是 `domain/employee/EmployeeExcelRow.java`。
3. 写一个 `PagedExportHandler<新查询, 新行>`，实现 `code`、`queryType`、`rowType`、`sheetName`、`fileNamePrefix` 以及 `count` 和 `fetchPage`（见接口定义）。`fetchPage` 每次只查一页并返回新列表，不要把全表放进字段。员工的例子是 `application/export/EmployeePagedExportHandler.java`。把它标成 `@Component`，启动时 `ExportHandlerRegistry` 会按 `code()` 收进去。
4. 在用户接口层加一个提交接口，把当前登录用户 id 和查询参数交给 `ExportApplicationService.submit(ownerId, code, query)`。员工的例子是 `POST /api/employees/exports`。

如果新导出要读别的数据，再在 domain 加仓储接口、在 infrastructure 实现。员工导出已经接好了；用户和任务分别在 `app_user`、`export_task` 表里。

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
exportApplicationService.submit(currentUser.getId(), "order", query);
```

之后仍然用 `GET /api/exports/{taskId}` 看进度，用 `GET /api/exports/{taskId}/download` 下载。

## 异步是怎么跑起来的

应用服务不调用 `executor.execute`，也不使用 Spring Boot 自带的 `applicationTaskExecutor`。

1. `POST /api/employees/exports` 进入 `EmployeeExportController`。
2. 控制器把请求体转成 `EmployeeExportQuery`。
3. `ExportApplicationService.submit` 生成任务号，状态记为 `QUEUED` 并落到 `export_task` 表（绑定提交用户），然后：

   `applicationEventPublisher.publishEvent(new ExportRequestedEvent(...))`

4. `ExportRequestedListener.onExportRequested` 同时标了 `@EventListener` 和 `@Async("exportTaskExecutor")`。`@EnableAsync` 在 `infrastructure/config/ExportAsyncConfig.java`。
5. 该方法跑在名为 `exportTaskExecutor` 的 `ThreadPoolTaskExecutor` 上。线程名前缀默认是 `excel-export-`。
6. 监听器按事件里的导出编码查 `ExportDefinitionRegistry`，判断属于哪个场景，再调用对应的公共导出方法（见下文「异步导出的三个公共方法」）。
7. 引擎把状态改为 `RUNNING`，分页写出，最后改为 `SUCCESS` 或 `FAILED`。

线程池和 `@EnableAsync` 在 `ExportAsyncConfig`。`ExportAsyncConfigurer` 把同一个 Bean 设成 `@Async` 的默认执行器，避免落到 `SimpleAsyncTaskExecutor`。核心线程数、最大线程数、队列容量、线程名前缀都在 `application.yml` 的 `export.executor` 下。队列满了使用 `AbortPolicy`，提交接口会把任务标成 `FAILED` 并返回通用错误码 `EXPORT_REJECTED`（原始原因只进 DB 和日志）。

不要改成 `@TransactionalEventListener`。提交不在数据库事务里，没有事务时那种监听不会执行。状态转换在仓储层用数据库条件更新做 CAS，重复事件只有一个能抢占执行。

`@Async` 依赖 Spring 代理。监听方法必须是 public，并由容器从外部调用。不要在同一个类里面直接调用 `onExportRequested`。

## 进度和内存

总行数来自一次 `count`。然后按 `export.page-size`（默认 1000，启动时校验必须在 100 到 5000 之间）循环：

1. 查询这一页。
2. 把这一页交给已经打开的 EasyExcel `ExcelWriter` 追加。
3. 进度设为 `(int) (已处理行数 * 100 / 总行数)`。
4. 这一页的列表只存在循环局部变量里，下一页会替换它，不会累积成全量列表。

写入阶段进度封顶 99%，文件关闭并且 `FileStorage.complete` 成功、任务标记 `SUCCESS` 之后进度才是 100。总行数为 0 时不除零，写出只有表头的文件并直接成功。

count 之后数据被删/改导致实际写出行数与总数不一致时，任务标记 `FAILED`（错误码 `EXPORT_ROW_COUNT_MISMATCH`）并删除半成品，不会少导出还报成功。单 sheet / 统计报表总数超过 xlsx 单 sheet 上限（1,048,575 行）时直接失败（`EXPORT_TOO_LARGE`），多 sheet 仍自动拆 sheet。

下载只看状态是不是 `SUCCESS`。还在排队或执行中时下载会返回 409。

EasyExcel 使用默认的 SXSSF 流式工作簿，没有打开 `inMemory(true)`。MyBatis-Plus 必须装分页插件（`MybatisPlusConfig`），否则 `selectPage` 会忽略页大小并把整表查出来。

种子数据只有 60 行，一页就写完了，轮询时多半已经是 `SUCCESS`。逐页进度日志是 DEBUG 级别。

## 任务落表与鉴权

任务号、归属用户、导出编码/场景、状态、进度、文件名、内部文件路径、文件大小、错误码/内部错误信息、查询参数、创建/更新/完成时间都在 `export_task` 表里。进程重启后任务仍可查询和下载（文件还在本机目录时）。

鉴权是 Spring Security + JWT（HS256、无状态、关闭 CSRF——因为用 Bearer token 且不使用 Cookie 会话）：

- `POST /api/auth/register` 注册（用户名 3–32 位字母数字 `_.-`，密码 8–72 位，BCrypt 存储），成功直接返回 token。注意：当前没有角色区分，任何注册用户都能导出全部员工数据；生产环境如不开放自助注册，设置 `AUTH_REGISTRATION_ENABLED=false` 关闭注册，账号改由管理员直接写入 `app_user` 表
- `POST /api/auth/login` 登录，失败统一返回 401「用户名或密码错误」，不泄露用户是否存在
- 其余 `/api/**` 接口必须带 `Authorization: Bearer <token>`，未登录返回 401
- 提交时任务绑定当前用户；查询/下载别人的任务统一返回 404

注意：事件仍是 JVM 内发布、文件仍存本机，所以多实例部署时任务能查到，但执行和文件不在同一实例的问题还没解决（需要 MQ/Outbox + 对象存储，本版未做）。

## 文件放在哪，上传接口在哪

生成的文件目录由 `export.file-dir` 决定，默认是进程工作目录下的 `./data/export`，启动时会创建。

`domain/storage/FileStorage.java` 是保存端口：

- `allocate` 准备本地路径，导出引擎按页写入
- `complete` 在文件写完后完成“上传”，并把返回值记到任务上
- `resolve` / `deleteQuietly` 用于下载和失败清理

现在生效的是 `infrastructure/storage/LocalFileStorage.java`。它的 `complete` 不上传，文件留在本地，任务表里记内部绝对路径；接口响应只返回文件名和大小，不返回路径。

阿里云 OSS 只写了注释掉的伪代码，没有 SDK，也不是 Spring Bean：

`src/main/java/com/example/excelexport/infrastructure/storage/AliyunOssFileStoragePseudoCode.java`

那个类不能当真实集成用。以后要上传，另写一个 `FileStorage` 实现并只注册那一个 Bean。伪代码里的下载方式也会变成按对象键签发 URL，而不是打开本地路径。

## 准备数据库

安装 MySQL 后执行（脚本是 UTF-8）：

```bash
mysql -uroot -p --default-character-set=utf8mb4 < sql/schema.sql
mysql -uroot -p --default-character-set=utf8mb4 < sql/seed.sql
```

`sql/schema.sql` 会创建库 `excel_export` 和表 `company_employee`、`app_user`、`export_task`。重复执行会删表重建。

已有库不要重跑 `schema.sql`，改执行增量迁移（只建新表、不删数据，可重复执行）：

```bash
mysql -uroot -p --default-character-set=utf8mb4 < sql/migration-2026-12-17-auth-export-task.sql
```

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

数据库账号密码和 JWT 密钥全部走环境变量，仓库里不写真实凭据：

```bash
export DB_USERNAME=你的数据库用户
export DB_PASSWORD=你的数据库密码
export JWT_SECRET=至少32字节的随机字符串
# 可选：DB_URL、JWT_EXPIRATION_SECONDS（默认 86400，上限 7 天）、EXPORT_FILE_DIR、EXPORT_PAGE_SIZE、EXPORT_SHEET_MAX_DATA_ROWS、AUTH_REGISTRATION_ENABLED
```

`application.yml` 里对应的是 `${DB_USERNAME}`、`${DB_PASSWORD}`、`${JWT_SECRET}`，没有默认值，缺了应用启动会失败；`JWT_SECRET` 至少 32 字节，请用随机生成的长字符串，不要用示例值。以前提交进仓库的数据库口令应按已泄露处理并轮换。轮换 `JWT_SECRET` 会使已签发 token 全部失效。生产环境必须经 HTTPS 反向代理接入，不要直接暴露 HTTP（密码和 Bearer token 会被窃听）。本地 MySQL 8 若报 "Public Key Retrieval is not allowed"，通过 `DB_URL` 自行追加 `allowPublicKeyRetrieval=true&useSSL=false`（仅限本地开发）。`core-pool-size` 不能大于 `max-pool-size`，`export.page-size` 必须在 100 到 5000 之间。

```bash
mvn spring-boot:run
```

或先打包再运行：

```bash
mvn -q -DskipTests package
java -jar target/async-excel-export-1.0.0.jar
```

默认端口 8080。数据库连不上或没设 `JWT_SECRET` 时应用起不来；导出过程中查询失败会把该任务标成 `FAILED`，接口只返回通用错误码，内部错误信息只记在任务表和日志里。

## 异步导出的三个公共方法（按场景分开）

按要求，不同场景各用一个公共方法，不融合成一个方法。
三种导出场景各有一个公共方法，每个方法的分页循环都写在自己的方法里，三个方法之间不互相调用，也没有再抽一个三方共用的分页循环。

| 场景 | 公共方法 | 提交入口 | 导出编码 |
|------|----------|----------|----------|
| 单 sheet 明细导出 | `domain/export/StreamingExcelExporter#execute(taskId, PagedExportHandler, query, pageSize)` | `POST /api/employees/exports` | `company-employee` |
| 多 sheet 导出 | `domain/export/MultiSheetStreamingExcelExporter#execute(taskId, MultiSheetExportDefinition, query, pageSize)` | `POST /api/employees/exports/status-sheets` | `company-employee-status-sheets` |
| 统计报表导出（SQL 有 GROUP BY / SUM / COUNT） | `domain/export/StatisticsReportExcelExporter#execute(taskId, StatisticsReportExportHandler, query, pageSize)` | `POST /api/employees/exports/department-report` | `department-statistics-report` |

进度和下载都用原来的接口：`GET /api/exports/{taskId}`、`GET /api/exports/{taskId}/download`。所有导出接口都必须带 JWT，且只能查自己的任务。

### 调用方怎么选

异步方式不变：提交时用 `ApplicationEventPublisher` 发布 `ExportRequestedEvent`，监听方法是 `@Async("exportTaskExecutor")`，跑在自建线程池上。

`ExportApplicationService.submit` 先用 `ExportDefinitionRegistry#queryTypeOf(code)` 校验编码已注册、查询参数类型匹配。
`ExportRequestedListener#onExportRequested` 按导出编码查 `ExportDefinitionRegistry#sceneOf(code)` 得到场景，再调用对应的公共方法：

```java
ExportScene scene = definitionRegistry.sceneOf(event.getExportCode());
switch (scene) {
    case MULTI_SHEET:
        multiSheetStreamingExcelExporter.execute(...);   // 多 sheet
        break;
    case STATISTICS_REPORT:
        statisticsReportExcelExporter.execute(...);      // 统计报表
        break;
    case SINGLE_SHEET:
    default:
        streamingExcelExporter.execute(...);             // 单 sheet 明细
        break;
}
```

这里只是分发。新增一种导出时：
- 单 sheet 明细：实现 `PagedExportHandler`（照 `EmployeePagedExportHandler`）。
- 多 sheet：实现 `MultiSheetExportDefinition`，里面列出若干个 `ExportSheet`，每个 sheet 有自己的 sheet 名、行类型、`count`、`fetchPage`（照 `EmployeeStatusMultiSheetExportDefinition`）。
- 统计报表：实现 `StatisticsReportExportHandler`（照 `DepartmentStatisticsReportHandler`）。

三种场景的导出编码不能重复，启动时 `ExportDefinitionRegistry` 会检查。

### 多 sheet 导出的步骤

打开一个工作簿，先把每个 sheet 的总条数查出来，合计作为进度的分母。然后按 sheet 列表逐个处理，对每个 sheet：

1. 查这个 sheet 的总条数；
2. 算总页数：总条数为 0 时是 0，否则 `(总条数 + 每页条数 - 1) / 每页条数`；
3. 从第 1 页到总页数，逐页查询、写入当前 sheet、丢掉这一页。

没有数据的 sheet 仍然会出现在文件里，并带表头。

xlsx 单个 sheet 最多 1,048,576 行（含表头），所以数据行上限是 1,048,575。某个 sheet 的数据超过上限时，接着写到下一个 sheet，名称是「原名_2」「原名_3」。上限可配置：

```yaml
export:
  sheet-max-data-rows: 1048575   # 环境变量 EXPORT_SHEET_MAX_DATA_ROWS
```

同一个工作簿里不同 sheet 可以有不同的行类型：多 sheet 用 `MultiSheetExcelWorkbookFactory`，工作簿级别不绑定行类型，`startSheet(sheetNo, sheetName, rowType)` 时按 sheet 设置表头。单 sheet 路径继续用原来的 `ExcelDocumentWriterFactory`，没有改。

示例「在职员工」「离职员工」：每个 sheet 固定自己的在职状态，提交参数里的姓名、部门、职位、性别会同时作用到两个 sheet；提交参数里的 status 会被 sheet 自己的状态覆盖。

```bash
curl -s -X POST http://localhost:8080/api/employees/exports/status-sheets \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{}'
```

种子数据 60 行时，文件里是「在职员工」54 行、「离职员工」6 行。把 `EXPORT_SHEET_MAX_DATA_ROWS=25` 启动再导一次，「在职员工」会拆成「在职员工」「在职员工_2」「在职员工_3」，分别 25、25、4 行。

### 统计报表导出的 SQL 写法

分页的单位是分组之后的一行（例如一个部门一行），不是原始明细。不要先查出全部明细再在内存里分组。

总数：用手写子查询统计分组后的行数，不用 MyBatis-Plus 分页插件对 GROUP BY 自动生成的 count（可能算成明细行数）：

```sql
SELECT COUNT(*) FROM (
    SELECT department
    FROM company_employee
    WHERE status = 1          -- 可选过滤条件
    GROUP BY department
) t
```

分页：在 GROUP BY 之后排序，排序字段必须能唯一确定一组，再 LIMIT：

```sql
SELECT department, COUNT(*) AS employee_count, SUM(salary) AS salary_sum
FROM company_employee
WHERE status = 1
GROUP BY department
ORDER BY department
LIMIT offset, pageSize
```

代码位置：`infrastructure/persistence/mapper/DepartmentStatisticsMapper`。分页那一页关掉插件自带的 count，和员工导出一致：

```java
Page<DepartmentStatisticsDO> page = new Page<>(pageNo, pageSize, false);
mapper.selectDepartmentGroupPage(page, query);
```

`StatisticsReportExcelExporter` 里：分组后行数为 0 时总页数是 0（仍写表头），否则 `(分组后行数 + 每页条数 - 1) / 每页条数`，从第 1 页到总页数逐页写入。

```bash
curl -s -X POST http://localhost:8080/api/employees/exports/department-report \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{}'
```

种子数据时，sheet「部门统计」有 6 行，列是 部门 / 人数 / 薪资合计。

## 接口

### 0. 注册 / 登录

```bash
# 注册（成功直接返回 token）
curl -s -X POST http://localhost:8080/api/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"username":"alice01","password":"password123"}'

# 登录
curl -s -X POST http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"alice01","password":"password123"}'
# 注册成功 201、重复用户名 409、参数校验失败 400；登录失败统一 401
# 响应: {"token":"...","tokenType":"Bearer","expiresInSeconds":86400,"userId":1,"username":"alice01"}
export TOKEN=上一步返回的token
```

### 1. 提交导出（单 sheet 明细）

立刻返回任务号，不等待文件生成。请求体可以省略，也可以只填要筛选的字段。必须带 token。队列满时返回 `FAILED`/`EXPORT_REJECTED`；`expiresAt` 当前恒为 null（尚未做文件过期清理）。

```bash
curl -s -X POST http://localhost:8080/api/employees/exports \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"department":"研发部","status":1}'
```

导出全部：

```bash
curl -s -X POST http://localhost:8080/api/employees/exports \
  -H "Authorization: Bearer $TOKEN" \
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
  "fileName": null,
  "fileSize": null,
  "errorCode": null,
  "createdTime": "2026-12-09 21:30:00",
  "finishedTime": null,
  "expiresAt": null
}
```

可筛字段：`name`（姓名模糊）、`department`、`position`、`gender`（1 男 / 2 女）、`status`（1 在职 / 0 离职）。

### 2. 查询进度

```bash
curl -s http://localhost:8080/api/exports/6f1c5b2e-1a2b-4c3d-9e8f-112233445566 \
  -H "Authorization: Bearer $TOKEN"
```

`status` 为 `QUEUED`、`RUNNING`、`SUCCESS`、`FAILED` 之一。`progressPercent` 是 0 到 100 的整数（写入阶段封顶 99，成功后 100）。失败时看通用错误码 `errorCode`，响应不包含服务器路径和原始错误信息。任务号不存在、或不是自己的任务，返回 404：

```json
{"message":"导出任务不存在: missing"}
```

### 3. 下载

仅当状态为 `SUCCESS`：

```bash
curl -fL -o company-employee.xlsx \
  -H "Authorization: Bearer $TOKEN" \
  http://localhost:8080/api/exports/6f1c5b2e-1a2b-4c3d-9e8f-112233445566/download
```

还在排队或执行中返回 409，例如 `任务尚未成功: {taskId}，当前状态: RUNNING`。文件被删掉返回 404。

工作表名是「公司员工」。列与员工表一致，性别和状态在表格里写成「男 / 女」「在职 / 离职」。

## 构建

```bash
mvn -q -DskipTests package
mvn -q test
```

除 `DepartmentStatisticsMapperDbTest` 外，测试不连接 MySQL：鉴权与任务落库的端到端测试用 H2（MySQL 模式）建表真实跑注册/登录/提交/查询/下载。`DepartmentStatisticsMapperDbTest` 连本机 `excel_export` 库，只读验证统计报表的分组 count 和分页 SQL，需要设置 `DB_USERNAME`/`DB_PASSWORD`，未设置或库不可用时跳过。测试覆盖进度公式、分页写出时不累积全量、事件提交后任务仍是排队、自定义线程池上的 `@Async`、EasyExcel 多页追加、多 sheet 每个 sheet 各自 count 和分页、超过单 sheet 行数上限时拆到「原名_2」、统计报表按分组后行数分页不重复不遗漏、监听器按导出编码分发到三个公共方法，以及四层依赖方向。

## 给 AI 编码助手

新增或修改异步 Excel 导出时，先读 skill，再按现有三种导出实现扩展：

- `.cursor/skills/async-excel-export/SKILL.md`
- `.claude/skills/async-excel-export/SKILL.md`
- `.agents/skills/async-excel-export/SKILL.md`

三份内容相同。

