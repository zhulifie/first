---
name: async-excel-export
description: >
  在本仓库（com.example.excelexport）或同样的 Java 8 / Spring Boot / MyBatis-Plus / EasyExcel 后端里新增或修改异步 Excel 导出时使用。
  用于决定改哪些层、新增哪些类、如何替换查询入参和导出行、如何用 ApplicationEventPublisher 提交、进度和下载怎么走、xlsx 写到哪里。
  三种场景必须分开实现：单 sheet 明细走 StreamingExcelExporter，多 sheet 走 MultiSheetStreamingExcelExporter，统计报表走 StatisticsReportExcelExporter。
  不要用这份 skill 把三种导出合成一个方法，也不要改这三个类里已经写好的分页循环。
---

# 异步 Excel 导出

按本仓库已有实现扩展导出。包名是 `com.example.excelexport`。技术栈是 Java 8、Spring Boot 2.7、MyBatis-Plus 3.5、EasyExcel 3.3、MySQL。新代码保持 Java 8：不要用 `var`、`List.of`、`record`。

先选定下面三种场景里的一种，只实现那一种的插件。三个公共方法已经存在，不要再写第四个导出引擎，也不要把它们互相调用或抽成一个共用的分页循环。

## 三种场景和入口

| 场景 | 枚举 | 公共方法 | 现有插件 | 导出编码常量 | 提交接口 |
| --- | --- | --- | --- | --- | --- |
| 单 sheet 明细 | `ExportScene.SINGLE_SHEET` | `StreamingExcelExporter.execute(String taskId, PagedExportHandler<?, ?> handler, Object query, int pageSize)` | `EmployeePagedExportHandler` | `EmployeePagedExportHandler.CODE` = `company-employee` | `POST /api/employees/exports`，`EmployeeExportController.submit` |
| 多 sheet | `ExportScene.MULTI_SHEET` | `MultiSheetStreamingExcelExporter.execute(String taskId, MultiSheetExportDefinition<?> definition, Object query, int pageSize)` | `EmployeeStatusMultiSheetExportDefinition`，每个 sheet 是 `EmployeeStatusExportSheet` | `EmployeeStatusMultiSheetExportDefinition.CODE` = `company-employee-status-sheets` | `POST /api/employees/exports/status-sheets`，`EmployeeSceneExportController.submitStatusSheets` |
| 统计报表（SQL 有 GROUP BY / SUM / COUNT） | `ExportScene.STATISTICS_REPORT` | `StatisticsReportExcelExporter.execute(String taskId, StatisticsReportExportHandler<?, ?> handler, Object query, int pageSize)` | `DepartmentStatisticsReportHandler` | `DepartmentStatisticsReportHandler.CODE` = `department-statistics-report` | `POST /api/employees/exports/department-report`，`EmployeeSceneExportController.submitDepartmentReport` |

进度和下载与场景无关，已经是通用接口，新导出不要再写一套：

- `GET /api/exports/{taskId}`：`ExportTaskController.progress` → `ExportApplicationService.requireTask(taskId, ownerId)`
- `GET /api/exports/{taskId}/download`：`ExportTaskController.download` → `ExportApplicationService.requireDownloadableFile(taskId, ownerId)`

鉴权是 Spring Security + JWT：`POST /api/auth/register`、`POST /api/auth/login` 免登录，其余 `/api/**`（三个提交入口、进度、下载）必须带 `Authorization: Bearer <token>`，未登录 401；任务绑定提交用户，查/下载别人的任务统一 404。

监听器按编码选方法，分发逻辑在 `ExportRequestedListener.onExportRequested`，不要把三个 `execute` 收成一个：

```java
ExportScene scene = definitionRegistry.sceneOf(event.getExportCode());
switch (scene) {
    case MULTI_SHEET:
        multiSheetStreamingExcelExporter.execute(event.getTaskId(),
                definitionRegistry.requireMultiSheet(event.getExportCode()), event.getQuery(), pageSize);
        break;
    case STATISTICS_REPORT:
        statisticsReportExcelExporter.execute(event.getTaskId(),
                definitionRegistry.requireStatistics(event.getExportCode()), event.getQuery(), pageSize);
        break;
    case SINGLE_SHEET:
    default:
        PagedExportHandler<?, ?> handler = handlerRegistry.require(event.getExportCode());
        streamingExcelExporter.execute(event.getTaskId(), handler, event.getQuery(), pageSize);
        break;
}
```

`pageSize` 来自配置 `export.page-size`（默认 1000，启动校验 100–5000），由监听器构造器注入。插件的 `fetchPage` 使用方法参数里的 `pageNo`、`pageSize`，不要自己再读配置。

## 必须遵守的约束

这些都是现有代码和 README 里已经落地的规则。新增导出时遵守，不要改引擎来绕开。

1. **分页流式写入，不把全量装进内存。** `fetchPage` 每次只查一页并返回新的 `List`。这一页只活在引擎的循环局部变量里，写完就丢掉。不要把各页追加进处理器字段，不要先 `select` 全表再在内存里切页或分组。
2. **三个公共方法保持独立。** `StreamingExcelExporter`、`MultiSheetStreamingExcelExporter`、`StatisticsReportExcelExporter` 各自有自己的分页循环，不互相调用，也没有第四个共用循环。新增导出只加插件和提交接口。
3. **DDD 四层，依赖只向内。** `interfaces → application → domain`。`infrastructure` 实现 domain 的接口。控制器不访问 Mapper，不依赖 infrastructure。application 不依赖 infrastructure，也不引用 `ThreadPoolTaskExecutor`。domain 不依赖 Spring、MyBatis、EasyExcel 的写出 API。导出行上的 `@ExcelProperty`（`com.alibaba.excel.annotation`）可以留在 domain，这是现有写法。`LayerDependencyTest` 会检查这些方向。
4. **异步只发事件。** `ExportApplicationService.submit` 不调用 `executor.execute`，也不使用 Spring Boot 自带的 `applicationTaskExecutor`。它调用 `ApplicationEventPublisher.publishEvent(new ExportRequestedEvent(...))`。
5. **监听方法 `@Async`，跑在自建线程池上。** `ExportRequestedListener.onExportRequested` 同时有 `@EventListener` 和 `@Async("exportTaskExecutor")`。线程池 Bean 在 `ExportAsyncConfig`，名称是 `ExportAsyncConfig.EXECUTOR_BEAN_NAME`（`exportTaskExecutor`），类型是 `ThreadPoolTaskExecutor`。`@EnableAsync` 在同一个配置类上。`ExportAsyncConfigurer.getAsyncExecutor` 把这个 Bean 设成 `@Async` 的默认执行器，避免落到 `SimpleAsyncTaskExecutor`。拒绝策略是 `AbortPolicy`。核心线程数、最大线程数、队列容量、线程名前缀在 `application.yml` 的 `export.executor` 下，线程名前缀默认 `excel-export-`。
6. **不要改成 `@TransactionalEventListener`。** 提交不在数据库事务里，没有事务时那种监听不会执行。状态转换在仓储层用数据库条件更新 CAS，重复事件只有一个能抢占。
7. **`@Async` 靠 Spring 代理。** `onExportRequested` 必须是 public，并由容器从外部调用。不要在同一个类里面直接调用它。
8. **MyBatis-Plus 必须有分页插件。** `MybatisPlusConfig` 注册了 `PaginationInnerInterceptor`。没有它时 `selectPage` 会忽略页大小并把整表查出来。分页查询使用 `new Page<DO>(pageNo, pageSize, false)`：第三个参数 `false` 关掉插件自带的 count。明细总数用 `selectCount`，统计报表总数用手写子查询。
9. **EasyExcel 用 SXSSF 流式写出。** `EasyExcelDocumentWriterFactory` 和 `EasyExcelMultiSheetWorkbookFactory` 都是 `.inMemory(Boolean.FALSE)`。不要打开 `inMemory(true)`。单 sheet 和统计报表走 `ExcelDocumentWriterFactory.open(file, rowType, sheetName)`。多 sheet 走 `MultiSheetExcelWorkbookFactory.open(file)`，工作簿级别不绑定行类型，每个 sheet 在 `startSheet(sheetNo, sheetName, rowType)` 时按自己的行类型写表头。同一个工作簿里不同 sheet 可以有不同的列。
10. **排序必须能稳定翻页。** 明细分页在仓储实现里按主键升序：`CompanyEmployeeRepositoryImpl.findPage` 在过滤条件之后调用 `wrapper.orderByAsc(CompanyEmployeeDO::getId)`。新的明细导出若仍用页码分页，`ORDER BY` 必须带主键或另一列唯一键，否则翻页会重复或漏行。统计报表在 `GROUP BY` 之后按能唯一确定一组的字段排序再 `LIMIT`。现有 SQL 是 `ORDER BY department`，`DepartmentStatisticsRepository` 说明 department 能唯一确定一组。这条写在 README「统计报表导出的 SQL 写法」和 `StatisticsReportExportHandler` 的类注释里。
11. **本仓库没有另外两条常被误加的规范。** 没有「查询必须带日期范围」。`EmployeeExportQuery` 的字段只有 `name`、`department`、`position`、`gender`、`status`，全是可选。也没有「字典在分页循环外获取」。性别和在职状态是当前页转行时写死的：`EmployeePagedExportHandler` 与 `EmployeeExcelRows` 的 `genderText` / `statusText`（1→男，2→女；1→在职，0→离职）。不要为此新增字典服务，也不要先把全表载入再翻译。

## 不要改的部分

下面这些已经通用，新导出不要复制、不要改成分场景各一份：

- `ExportAsyncConfig`、`ExportAsyncConfigurer`：线程池和 `@EnableAsync`
- `ExportApplicationService`：建任务、发事件、查进度、取下载文件
- `ExportRequestedEvent`、`ExportRequestedListener`：事件和按场景分发
- `ExportHandlerRegistry`、`ExportDefinitionRegistry`：启动时按 Spring 注入的列表登记
- `StreamingExcelExporter`、`MultiSheetStreamingExcelExporter`、`StatisticsReportExcelExporter`、`ExportProgress`
- `EasyExcelDocumentWriterFactory`、`EasyExcelMultiSheetWorkbookFactory`
- `DbExportTaskRepository`：任务落在 `export_task` 表（用户在 `app_user` 表），状态转换用条件更新 CAS。事件仍是 JVM 内发布，不要擅自改成消息队列
- `infrastructure/security`：Spring Security 配置、JWT 签发/校验过滤器（HS256、无状态、关闭 CSRF）
- `LocalFileStorage`：当前唯一生效的 `FileStorage` Bean
- `ExportTaskController`、`ExportTaskAssembler`、`ExportTaskResponse`、`ApiExceptionHandler`
- `MybatisPlusConfig`、`ExcelExportApplication`（`@MapperScan("com.example.excelexport.infrastructure.persistence.mapper")`）

`AliyunOssFileStoragePseudoCode` 不是 Spring Bean，不能当真实上传用。以后要换存储，另写一个 `FileStorage` 实现并且只注册那一个 Bean。

任务状态在 `export_task` 表里，重启后仍可查询/下载。文件仍存本机、事件仍是 JVM 内发布，多实例时执行与文件不在同一实例的问题未解决（需 MQ/Outbox + 对象存储）。测试用的 `InMemoryExportTaskRepository` 在 test 源码里，不要注册成生产 Bean。

## 查询入参和导出行怎么换

HTTP 请求体、领域查询对象、Excel 行、HTTP 响应是四种不同的类型。

| 角色 | 现有类型 | 新导出怎么换 |
| --- | --- | --- |
| 请求体 | `interfaces/dto/EmployeeExportRequest` | 筛选字段不同就新建一个 DTO。字段都可空。控制器用 `@RequestBody(required = false)` |
| 领域查询参数 `Q` | `domain/employee/EmployeeExportQuery`（Lombok `@Value`） | 筛选字段就是这种导出的条件。提供全参构造和 `empty()`。空字段表示不按该列过滤 |
| 导出行 `R` | 明细 `domain/employee/EmployeeExcelRow`；报表 `domain/report/DepartmentStatisticsExcelRow` | 新建行类型，字段用 `@ExcelProperty(value = "列名", index = n)`。这是写入 xlsx 的行，不是接口响应 |
| 提交和进度响应 | `ExportTaskResponse` | 不要换。控制器一律 `ExportTaskAssembler.toResponse(task)` |

`EmployeeExportRequest` / `EmployeeExportQuery` 的字段：`name`（姓名模糊）、`department`（精确）、`position`（精确）、`gender`（1 男 / 2 女）、`status`（1 在职 / 0 离职）。三个现有导出共用这一对类型，是因为它们筛的都是 `company_employee`。新导出的筛选列不同时，不要往 `EmployeeExportQuery` 上堆字段，另写查询类型，并让处理器的 `queryType()` 返回它。

控制器把请求体转成查询对象。请求体为 null 时用 `empty()`，不要传 null 进 `submit`，除非查询类型允许并且 `queryType()` 仍能对上。现有写法：

```java
private static EmployeeExportQuery toQuery(EmployeeExportRequest request) {
    if (request == null) {
        return EmployeeExportQuery.empty();
    }
    return new EmployeeExportQuery(
            request.getName(),
            request.getDepartment(),
            request.getPosition(),
            request.getGender(),
            request.getStatus());
}
```

`ExportApplicationService.submit` 会调用 `ExportDefinitionRegistry.queryTypeOf(exportCode)`。编码未注册抛 `IllegalArgumentException`（「未注册的导出类型」），由 `ApiExceptionHandler` 转成 400。查询对象非 null 且不是该类型的实例，同样 400，消息是「查询参数类型不匹配，期望 」加类名。引擎里还会再检查一次，不匹配则把任务标成 `FAILED`。

仓储里的过滤与现有员工查询对齐：`count` 和 `fetchPage` 使用同一套条件。字符串先 `trim`，空白不当条件。员工实现是 `name` 用 `like`，其余用 `eq`。排序只加在分页查询上，不要加在 `count` 上。

Excel 里的性别、状态、金额、日期在**当前页**的行转换里格式化，不在 SQL 里拼中文。金额 `setScale(2, RoundingMode.HALF_UP)`。日期 `yyyy-MM-dd`，时间 `yyyy-MM-dd HH:mm:ss`。单 sheet 员工的转换写在 `EmployeePagedExportHandler` 私有方法里。多 sheet 员工 sheet 用包内可见的 `EmployeeExcelRows.toRow`，避免两个 sheet 列格式不一致。不要为了共用转换去改 `EmployeePagedExportHandler`。

## 异步怎么提交

应用服务的方法签名是 `ExportApplicationService.submit(Long ownerId, String exportCode, Object query)`，返回 `ExportTask`。

它做的事：

1. 编码空白则抛 `IllegalArgumentException`（「导出类型不能为空」）。
2. `definitionRegistry.queryTypeOf(exportCode)` 确认编码已注册，并校验查询参数类型。
3. `ExportTask.queued(ownerId, exportCode, scene, queryParams)` 生成 UUID 任务号，状态 `QUEUED`，进度 0。
4. `taskRepository.save(task)` 落到 `export_task` 表。
5. `eventPublisher.publishEvent(new ExportRequestedEvent(this, taskId, exportCode, query))`。
6. 立刻返回任务快照。正常情况下状态是 `QUEUED`（异步线程可能已开始甚至跑完，以进度接口为准）；队列满时返回 `FAILED`/`EXPORT_REJECTED`。ownerId 为空时在建任务前抛 `IllegalArgumentException`。

队列满时 `publishEvent` 会带出 `RejectedExecutionException`。`submit` 用 CAS 把任务标成 `FAILED`（错误码 `EXPORT_REJECTED`），并且不把这个拒绝异常再抛出去。其他运行时异常会先 `tryFail` 再抛出。

控制器只做这一件事（以单 sheet 为例，另外两个入口同样）：

```java
@PostMapping
public ExportTaskResponse submit(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                 @RequestBody(required = false) EmployeeExportRequest request) {
    return ExportTaskAssembler.toResponse(
            exportApplicationService.submit(currentUser.getId(), EmployeePagedExportHandler.CODE, toQuery(request)));
}
```

新导出的编码用插件上的 `public static final String CODE`，控制器引用这个常量，不要在控制器里另写一份字符串。

监听器在 `excel-export-` 线程上执行。它只按 `ExportDefinitionRegistry.sceneOf` 分发，插件不需要自己找线程池。

登记方式：把插件标成 `@Component`。启动时 Spring 注入列表，不需要再写注册代码。

- `PagedExportHandler` 进入 `ExportHandlerRegistry`（按 `code()`），并在 `ExportDefinitionRegistry` 登记为 `SINGLE_SHEET`。
- `MultiSheetExportDefinition` 只进入 `ExportDefinitionRegistry`，场景 `MULTI_SHEET`。
- `StatisticsReportExportHandler` 只进入 `ExportDefinitionRegistry`，场景 `STATISTICS_REPORT`。

三种场景的 `code()` 都不能重复，也不能为空。重复时启动失败，消息是「导出编码重复」。`ExportSheet` 的实现类不要实现 `PagedExportHandler`，也不要标成 `@Component`。`ExportSheet` 的类注释写明：一旦实现了 `PagedExportHandler`，会被单 sheet 注册表当成独立导出收进去。现有的 `EmployeeStatusExportSheet` 不是 Bean，由 `EmployeeStatusMultiSheetExportDefinition` 的构造器 `new` 出来。

因此：**新导出不要改 `ExportRequestedListener` 的 switch。** 选对接口，场景就定了。

## 进度和下载

状态只有 `ExportTaskStatus` 的四个值：`QUEUED`、`RUNNING`、`SUCCESS`、`FAILED`。

引擎先用 `taskRepository.tryMarkRunning(taskId)` 做 CAS 抢占（`QUEUED→RUNNING`），抢不到（重复事件/终态）直接跳过，不改状态。然后：

1. `count` 得到分母。总行数小于 0 时按 0。
2. 按页 `fetchPage`，`ExcelDocumentWriter.write` 或 `MultiSheetExcelWorkbook.write` 追加这一页。
3. `taskRepository.updateProgress(taskId, ExportProgress.percent(已处理行数, 总行数))`。

`ExportProgress.percent`：总行数或已处理行数小于等于 0 时返回 0；写入阶段封顶 99；否则 `(int) (processed * 100 / total)`。总行数为 0 不除零，写出只有表头的文件，随后成功。结束时校验已处理行数与总数一致，不一致标 `FAILED`（`EXPORT_ROW_COUNT_MISMATCH`）并删除半成品；单 sheet/统计报表总数超 1,048,575 直接失败（`EXPORT_TOO_LARGE`）。

`FileStorage.complete` 成功之后才 `taskRepository.trySucceed(taskId, stored, fileName, fileSize)`，进度写成 100、状态写成 `SUCCESS`；CAS 失败则删除文件。禁止空路径成功。

下载只看状态是不是 `SUCCESS`，不看进度是不是 100。`requireDownloadableFile` 在状态不是 `SUCCESS` 时抛 `ExportNotReadyException`，消息是「任务尚未成功: {taskId}，当前状态: {status}」，HTTP 409。文件不存在抛 `ExportFileMissingException`，消息是「导出文件不存在或已被删除: {taskId}」，HTTP 404。任务号不存在抛 `ExportTaskNotFoundException`，消息是「导出任务不存在: {taskId}」，HTTP 404。

响应字段固定为 `ExportTaskResponse`：`taskId`、`exportCode`、`status`、`progressPercent`、`fileName`、`fileSize`、`errorCode`、`createdTime`、`finishedTime`、`expiresAt`。不返回服务器绝对路径和原始错误信息。

下载的 `Content-Type` 是 `application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`。`Content-Disposition` 里 ASCII 的 `filename` 用磁盘文件名；`filename*` 在 `ExportTaskController.contentDisposition` 里写死为「公司员工.xlsx」。这是现有控制器的行为。新导出继续用这个下载接口，不要为了改中文文件名再复制一个下载控制器。

三种循环的差别（引擎已实现，插件不要重写）：

- 单 sheet：`while (processed < total)`，页码从 1 递增。某一页为空就停止。另有页数上限 `total / pageSize + 2`，超过则失败，防止分页不停。
- 多 sheet：先对每个 sheet 调用 `count`，合计作为进度分母。每个 sheet 的总页数：总条数为 0 时是 0，否则 `(总条数 + 每页条数 - 1) / 每页条数`。从第 1 页循环到总页数。没有数据的 sheet 仍然写出，并带表头。
- 统计报表：分母是分组之后的行数，总页数公式与多 sheet 相同。分页单位是分组后的一行，不是原始明细。

xlsx 单个 sheet 最多 1,048,576 行（含表头），数据行上限是 `MultiSheetStreamingExcelExporter.XLSX_MAX_DATA_ROWS_PER_SHEET`（1,048,575）。多 sheet 导出里某个逻辑 sheet 超过 `export.sheet-max-data-rows`（环境变量 `EXPORT_SHEET_MAX_DATA_ROWS`，默认 1,048,575）时，继续写到「原名_2」「原名_3」。sheet 名最长 31，非法字符 `\ / ? * [ ] :` 会换成下划线。这个拆分在 `MultiSheetStreamingExcelExporter` 内部，插件不要自己拆 sheet。

## 文件存在哪

目录由 `export.file-dir`（环境变量 `EXPORT_FILE_DIR`）决定，默认是进程工作目录下的 `./data/export`。数据库与 JWT 配置走环境变量 `DB_URL`/`DB_USERNAME`/`DB_PASSWORD`/`JWT_SECRET`，无默认值。`LocalFileStorage` 在启动时 `createDirectories`。

引擎的顺序：

1. `FileStorage.allocate(fileName)` 得到本地路径，按页写入这个路径。
2. 工作簿 `close` 成功之后，`FileStorage.complete(path)`。本地实现不上传，返回绝对路径，记到任务表的内部 `file_path` 列，不对外返回。
3. 写出或关闭失败时 `FileStorage.deleteQuietly`，任务 `FAILED`。`complete` 失败同样删除文件并 `FAILED`。

文件名是 `{前缀}-{任务号}.xlsx`。前缀用插件的 `fileNamePrefix()`，空白则退回 `code()`。前缀里非 `A-Za-z0-9-_` 的字符换成 `_`，任务号里非 `A-Za-z0-9-` 的字符去掉。现有前缀：

- `company-employee`
- `company-employee-status-sheets`
- `department-statistics-report`

`data/` 已在 `.gitignore` 里。不要把生成的 xlsx 提交进仓库。

## 新增单 sheet 明细

适用：一个工作簿一个 sheet，一行是一条明细，没有 GROUP BY。照 `EmployeePagedExportHandler`。

要新增或修改的层：

1. **domain**  
   - 查询类型，照 `EmployeeExportQuery`。  
   - 行类型，照 `EmployeeExcelRow`。  
   - 若数据不是现有的 `CompanyEmployeeRepository`，再加领域对象和仓储接口。接口只声明 `count` 与 `findPage(query, pageNo, pageSize)`，返回领域对象列表，不返回 MyBatis 的 `Page`。
2. **infrastructure**（只有新表或新 SQL 时才加）  
   - `infrastructure/persistence/dataobject` 放 DO，`@TableName` 只留在这一层。  
   - `infrastructure/persistence/mapper` 放 Mapper。明细表照 `CompanyEmployeeMapper extends BaseMapper<DO>`。  
   - `infrastructure/persistence/repository` 放 `@Repository` 实现。`count` 用 `selectCount(同一套过滤)`。`findPage` 在过滤之后 `orderByAsc(主键)`，再 `mapper.selectPage(new Page<DO>(pageNo, pageSize, false), wrapper)`，把记录转成领域对象后返回。`pageNo < 1` 或 `pageSize < 1` 抛 `IllegalArgumentException`。  
   - 新的 Mapper 放在已扫描的包 `com.example.excelexport.infrastructure.persistence.mapper`，不要改启动类的 `@MapperScan` 字符串，也不要让启动类 import Mapper。
3. **application**  
   新增 `@Component`，实现 `PagedExportHandler<新查询, 新行>`，照 `EmployeePagedExportHandler` 实现这七个方法：`code`、`queryType`、`rowType`、`sheetName`、`fileNamePrefix`、`count`、`fetchPage`。`fetchPage` 向仓储要一页，转成行，返回新列表。不要在字段里缓存全表。`CODE` 用 `public static final String`。
4. **interfaces**  
   需要新筛选字段时加请求 DTO。加一个 `@RestController`，`POST` 里调用 `exportApplicationService.submit(currentUser.getId(), 新处理器.CODE, toQuery(request))`（currentUser 为 `@AuthenticationPrincipal AuthenticatedUser`），用 `ExportTaskAssembler.toResponse` 返回。不要在这里查进度或下载。

不需要改监听器、三个引擎、线程池、任务仓储、文件存储。

`EmployeePagedExportHandler.fetchPage` 的形状：

```java
public List<EmployeeExcelRow> fetchPage(EmployeeExportQuery query, int pageNo, int pageSize) {
    List<CompanyEmployee> employees = employeeRepository.findPage(query, pageNo, pageSize);
    if (employees == null || employees.isEmpty()) {
        return new ArrayList<EmployeeExcelRow>();
    }
    List<EmployeeExcelRow> rows = new ArrayList<EmployeeExcelRow>(employees.size());
    for (CompanyEmployee employee : employees) {
        rows.add(toRow(employee));
    }
    return rows;
}
```

新插件换成自己的查询类型、行类型和仓储方法，循环结构保持这样。

## 新增多 sheet

适用：一个工作簿里多个逻辑 sheet，每个 sheet 有自己的名称、行类型、`count`、`fetchPage`。照 `EmployeeStatusMultiSheetExportDefinition` 和 `EmployeeStatusExportSheet`。

要新增的类：

1. 查询类型。筛选列与员工相同就可以继续用 `EmployeeExportQuery`，不要复制一份。
2. 每个 sheet 的行类型。列相同就复用 `EmployeeExcelRow`。列不同则各自一个带 `@ExcelProperty` 的行类。
3. 每个 sheet 一个类，实现 `ExportSheet<Q, R>`，**不要**实现 `PagedExportHandler`，**不要**加 `@Component`。方法是 `sheetName`、`rowType`、`count`、`fetchPage`。
4. 一个 `@Component`，实现 `MultiSheetExportDefinition<Q>`。方法是 `code`、`queryType`、`fileNamePrefix`、`sheets`。`sheets()` 返回构造时装好的不可变列表，顺序就是写出顺序。列表不能为空，否则引擎把任务标成 `FAILED`（「多 sheet 导出至少要定义一个 sheet」）。
5. 一个提交用的 `POST`，`exportApplicationService.submit(currentUser.getId(), 定义类.CODE, query)`。

现有示例是两个 sheet：「在职员工」固定 `status = 1`，「离职员工」固定 `status = 0`。提交参数里的姓名、部门、职位、性别会同时作用到两个 sheet；提交参数里的 `status` 被 sheet 自己的状态覆盖。覆盖时新建查询对象，不要改调用方手里的那一个。`EmployeeStatusExportSheet.withStatus`：

```java
private EmployeeExportQuery withStatus(EmployeeExportQuery query) {
    if (query == null) {
        return new EmployeeExportQuery(null, null, null, null, Integer.valueOf(status));
    }
    return new EmployeeExportQuery(
            query.getName(),
            query.getDepartment(),
            query.getPosition(),
            query.getGender(),
            Integer.valueOf(status));
}
```

`count` 和 `fetchPage` 都必须走这个覆盖后的查询。员工行用 `EmployeeExcelRows.toRow`。

数据仍来自 `company_employee` 时，继续注入 `CompanyEmployeeRepository`，不要在 sheet 里直接用 Mapper。

## 新增统计报表

适用：SQL 里有 `GROUP BY`、`SUM`、`COUNT` 等聚合，一行是一组，不是一条明细。照 `DepartmentStatisticsReportHandler`、`DepartmentStatisticsRepository`、`DepartmentStatisticsMapper`。

不要走 `PagedExportHandler` / `StreamingExcelExporter`。那条路径的 `count` 是明细行数。

要新增的类：

1. 查询类型。过滤的是分组前的明细列时，可以复用 `EmployeeExportQuery`。
2. 报表行，照 `DepartmentStatisticsExcelRow`。现有列是「部门」「人数」「薪资合计」。
3. domain 仓储接口，两个方法都在数据库里完成分组。现有方法：  
   `long countDepartmentGroups(EmployeeExportQuery query)`  
   `List<DepartmentStatistics> findDepartmentGroupPage(EmployeeExportQuery query, int pageNo, int pageSize)`
4. infrastructure 的 Mapper 用手写 `@Select`，不要用分页插件对 `GROUP BY` 自动生成的 count（它可能把明细行数当成组数）。总数：

```sql
SELECT COUNT(*) FROM (
    SELECT department
    FROM company_employee
    WHERE status = 1
    GROUP BY department
) t
```

分页：`GROUP BY` 之后按唯一确定一组的列排序，`LIMIT` 交给分页插件。调用方传 `new Page<DepartmentStatisticsDO>(pageNo, pageSize, false)`。现有语句的排序是 `ORDER BY department`：

```sql
SELECT department, COUNT(*) AS employee_count, SUM(salary) AS salary_sum
FROM company_employee
WHERE status = 1
GROUP BY department
ORDER BY department
LIMIT offset, pageSize
```

过滤条件与 `DepartmentStatisticsMapper` 保持同一套 `<where>`：`name` 用 `LIKE`，`department`、`position`、`gender`、`status` 用等值，条件为空则不加。`count` 与分页两条 SQL 的 `WHERE` 必须一致。

5. `@Repository` 实现把 DO 转成领域对象 `DepartmentStatistics`，不要把 `Page` 传出基础设施层。
6. `@Component` 实现 `StatisticsReportExportHandler<Q, R>`，照 `DepartmentStatisticsReportHandler`：`code`、`queryType`、`rowType`、`sheetName`、`fileNamePrefix`、`count`、`fetchPage`。`fetchPage` 只转换这一页分组结果。现有 sheet 名是「部门统计」，前缀是 `department-statistics-report`。
7. `POST` 提交，`exportApplicationService.submit(currentUser.getId(), DepartmentStatisticsReportHandler.CODE, query)` 这种形式，编码换成新处理器的 `CODE`。

`StatisticsReportExcelExporter` 里：分组后行数为 0 时总页数是 0，仍写表头；否则按总页数从第 1 页写到最后一页。插件不用实现这个循环。

## 新增导出时的文件清单

单 sheet，且要读一张新表时，通常是这些文件（名字按业务换，包不要换）：

- `domain/<聚合>/...ExportQuery.java`
- `domain/<聚合>/...ExcelRow.java`
- `domain/<聚合>/...Repository.java`
- `infrastructure/persistence/dataobject/...DO.java`
- `infrastructure/persistence/mapper/...Mapper.java`
- `infrastructure/persistence/repository/...RepositoryImpl.java`
- `application/export/...PagedExportHandler.java`（`@Component`，实现 `PagedExportHandler`）
- `interfaces/dto/...ExportRequest.java`
- `interfaces/rest/...ExportController.java`

多 sheet 把处理器换成 `application/export/...MultiSheetExportDefinition.java`，另加若干 `ExportSheet` 类。统计报表把处理器换成实现 `StatisticsReportExportHandler` 的类，Mapper 用注解 SQL 而不是 `BaseMapper.selectPage`。

只读 `company_employee`、筛选列又与员工相同的，不要新建查询类和表，复用 `EmployeeExportQuery`、`EmployeeExportRequest`、`CompanyEmployeeRepository`。

业务表若是新的，可以加表和 `sql/` 脚本。导出任务统一落在 `export_task` 表，不要为新导出再建任务表。

## 实现后自检

- 新编码与 `company-employee`、`company-employee-status-sheets`、`department-statistics-report` 都不相同，三种注册表之间也不重复。
- 只实现了三种接口里的一种。`ExportSheet` 没有实现 `PagedExportHandler`。
- `count` 与 `fetchPage` 的过滤条件一致。明细 `ORDER BY` 带主键或唯一键。统计报表的 count 是分组后的行数，分页 SQL 在 `GROUP BY` 之后排序。
- 没有任何字段累积全部分页结果。`Page` 的第三个参数是 `false`。
- 控制器只调用 `ExportApplicationService.submit`。没有新的进度接口、下载接口、线程池或 `executor.execute`。
- 领域层没有 MyBatis、没有 Spring、没有 EasyExcel 的 write API。
- 提交后立刻返回 `QUEUED`。进度用 `GET /api/exports/{taskId}`。只有 `SUCCESS` 时 `GET /api/exports/{taskId}/download` 才返回文件；写入阶段进度封顶 99，`RUNNING` 时下载是 409，100 只出现在 `SUCCESS`。
