# AGENTS.md

## 项目概述

- **类型**: Spring Boot 3.5.16 REST API 后端
- **Java**: 21
- **数据库**: MariaDB 10.11 + MyBatis Plus 3.5.15 ORM
- **认证**: Spring Security + JWT (jjwt 0.11.5)
- **构建**: Maven 多模块 (common, app, generator)
- **缓存**: Redis 缓存
- **连接池**: HikariCP
- **文件存储**: 腾讯云 COS + 本地存储
- **邮件**: Spring Mail
- **API 文档**: Springdoc OpenAPI (Swagger)
- **链路追踪**: OpenTelemetry
- **序列化**: Jackson（Spring Boot 原生）

## 包结构

完整目录与各层职责见 [`docs/structure.md`](docs/structure.md)。Controller、DTO、VO 按端别组织；业务与技术能力按 **`usecase/`（跨模块编排与聚合视图）→ `service/`（单业务域核心）→ `infra/`（纯技术基础设施）** 单向分层组织；`pojo/bo/` 按业务域组织；Mapper、Entity 与公共基础设施按各自职责分层。

## 分层架构约定

```
Controller → [UseCase（跨模块编排/聚合视图，按需）] → Service（单领域核心）→ Infra（技术能力）→ Mapper
     ↓                        ↓                              ↓
   DTO/VO                     BO                             BO
```

- Controller 只做参数提取、鉴权声明、DTO/BO/VO 转换（含 `controller/open/` 的 OpenAPI 字段裁剪）和调用下层，不做业务逻辑；简单 CRUD 允许直接调用 `service/`，不造无意义的 `usecase/` 透传类
- **单向依赖（`usecase → service → infra`）**：`infra/` 零业务依赖；`service/` 只处理本领域核心规则，禁止反向依赖 `usecase/`；跨模块编排与页面聚合视图归入 `usecase/`（不含端别透传层），跨模块副作用优先通过 Spring 事件解耦；非必要不做强一致副流程，默认使用 `@TransactionalEventListener(AFTER_COMMIT)` + `@Async` 隔离主副流程，仅强一致场景在事务内同步落库或写 Outbox
- **接口最小化**：仅多实现/策略扩展点（如 `StorageService`、`OTPStrategyService`、`NotificationService`、`OutboxHandler`）定义接口；单一实现的业务类直接作为具体类位于域根目录，域内辅助类使用 package-private 放在同包内，不新建 1:1 空壳接口与 `impl/` 子包
- **禁止使用 `com.baomidou.mybatisplus.extension.service.impl.ServiceImpl`（及 `IService`）**：所有数据库操作必须在 Mapper 层实现，由业务层调用语义化的 Mapper 方法；业务层不得直接构造 `LambdaQueryWrapper` / `LambdaUpdateWrapper`。详细规则见 [`docs/standard.md`](docs/standard.md) 的「Service」章节。
- Mapper 接口继承 MyBatis Plus 的 `BaseMapper<Entity>`；常规查询与条件更新优先在 Mapper 的 `default` 方法中使用 `LambdaQueryWrapper` / `LambdaUpdateWrapper`，不另写 SQL 注解或 XML。仅在 Wrapper 无法清晰表达所需 SQL 或有明确性能需求时使用注解/XML，并说明原因；XML 文件同名放在 `resources/mapper/` 下。详细规则见 [`docs/standard.md`](docs/standard.md) 的「Mapper」章节。

## 数据库变更规范

详细规范见 [`docs/standard.md`](docs/standard.md) 和 [`db/DEVELOPMENT.md`](db/DEVELOPMENT.md)。

1. 数据库采用 Atlas 声明式管理，`db/schema.sql` 是唯一真实来源
2. **禁止直接修改 entity 类**，变更流程：修改 `db/schema.sql` → 开发环境执行 `./db/migrate.sh dev apply` 同步数据库 → 使用 `generator` 模块重新生成 entity/mapper（仅需自定义 SQL 时按需维护 `resources/mapper/` 下同名 XML）
3. generator 模块通过注解驱动代码生成（如 `@ModelEnum` / `@ModelEnums` 生成枚举类）
4. CI 通过 `db/migrate.sh prod apply` 同步数据库

## 代码规范

1. 接口保持 RESTFul 风格：资源名用复数，路由体现层级关系，如 `POST /app/session/` 而非 `POST /app/user/login`
2. 列表请求复用 `PageRequestDTO`，列表响应复用 `PageResultVO`
3. 请求体必须用 DTO 接收，响应体必须用 VO 返回，禁止直接暴露 entity
4. 完全信任 Controller 预处理后的入参，Service 层不做重复非空判断、不做分页参数兜底、不做防御性编码
5. 多入参时定义独立入参类（如 service 层使用 BO 类），以便后续扩展
6. 注释应说明「为什么这样做」而非「做了什么」（逻辑简单时无需注释）
7. 返回头像、缩略图、列表封面等需要即时缩放的图片链接时，**必须**通过 `ImageResizePreset`（`AVATAR` / `THUMBNAIL` / `COVER`）配合 `ResourceService.getResourceReadUrl(s)` 统一附加缩放参数，禁止在业务代码中手写 `eo-img.resize=...` 拼接；用户头像与组织头像在所有接口中一律使用 `ImageResizePreset.AVATAR`（`w/64/h/64`），以保证跨页面 URL 一致并复用浏览器缓存；仅详情页原图与附件下载才直接返回未缩放链接
8. **对外产品名称统一使用「白箱」**：禁止在 Swagger/OpenAPI 文档、MCP 工具描述、Schema 示例与对外提示文案中出现「龙联 OA」相关字眼（仓库名、Java 包名与 `longlian.*` 配置前缀等底层技术标识除外）
9. **所有接口响应 ID 字段必须以字符串返回**：`pojo/vo/**` 下所有 `id`、`*Id`、`*Ids` 字段必须使用 `String` 或标注 `@JsonLongIdString` 并声明 `@Schema(type = "string")`，由 `ArchitectureRulesTest#voIdFieldsShouldSerializeAsString` 强制守门
10. **禁止在循环内操作外部资源**：无特殊理由禁止在循环或 `forEach`/`Stream` 迭代回调中逐条操作数据库、HTTP、Redis、对象存储远程 IO 或邮件，必须尽可能批量处理；确有正当理由须标注 `@AllowExternalIoInLoop(reason = "...")`，由 `ExternalIoInLoopRulesTest` 强制守门（详见 [`docs/standard.md`](docs/standard.md) 第 20 条）

## 通用返回格式

```java
Result<T>  // code=0 成功, 非0 异常; msg 提示; data 业务数据
```
异常统一通过 `AppException` 抛出，由 `GlobalExceptionHandler` 捕获转换为 `Result`。

### 响应包装与序列化约定

- Controller 的业务方法只返回 VO、分页对象或 `void`，由 `ResultResponseBodyAdvice` 自动包装为 `Result<T>`。
- 需要覆盖默认成功提示时使用 `@ResponseMessage`；文件下载等原始响应使用 `@NotWrap`。
- Controller 禁止手动返回 `Result.success(...)`，异常处理器返回的 `Result` 保留原样，避免重复包装。
- HTTP JSON 响应与内部 JSON 读写统一使用 Spring Boot 原生 Jackson（`JacksonConfig`），时间格式使用 `yyyy-MM-dd HH:mm:ss`；POJO/Record 默认省略 `null` 字段（需显式输出 `null` 键的契约类使用 `@JsonInclude(JsonInclude.Include.ALWAYS)`），`@JsonLongIdString` 标注的 Long ID 序列化为字符串；`ResultResponseBodyAdvice` 在命中 `StringHttpMessageConverter` 时将包装后的 `Result` 序列化为 JSON 并声明 `application/json`，保留 Spring Boot 默认转换器顺序。

## 已有基础设施（可直接复用）

| 能力 | 关键类/方式 |
|---|---|
| 异步执行 | `@Async` + 虚拟线程（`VirtualThreadTaskExecutor`），如邮件发送 |
| 认证鉴权 | `JwtAuthenticationFilter` 从 Header 解析 JWT；支持邮箱验证码 + 用户名密码两种登录 |
| JWT 黑名单 | 登出时 JWT 加入 MariaDB 黑名单表 `token_blacklist` (`TokenBlacklistService`)，按 `expired_at` 实现 TTL 过期 |
| 文件上传 | `ResourceService` 统一入口，`StorageServiceFactory` 根据配置自动路由 COS/本地/空实现，云存储客户端按配置按需初始化；图片读取链接缩放统一使用 `ImageResizePreset`（`AVATAR` / `THUMBNAIL` / `COVER`） |
| 通知 | `NotificationManager` + `EmailNotificationService`，异步发送邮件 |
| 链路追踪 | `TraceIdFilter` 生成 TraceId，OpenTelemetry 自动埋点；API 结果计数是 `ApiResultMetrics`（`app.result`） |
| 定时任务 | `ScheduledTask` 接口定义任务，`ScheduledTaskEngine` 调度引擎（Spring Cron），手动触发通过 `admin/ScheduledTaskController` |
| 分布式锁 | `RedissonConfig` 提供 `RedissonClient`，`infra/lock/LockService` 统一封装分布式锁（`acquire` / `tryAcquire` / `tryAcquireOrThrow`） |
| 事务外异步投递 | `infra/outbox/OutboxService` + `OutboxHandler` 扩展点（如邮件通知投递） |
| 幂等与限流 | `infra/idempotency/IdempotencyService` / `OpenWriteCommandService`、`infra/ratelimit/OpenApiRateLimitService` |
| 企划权限与可见性 | `service/project/PlanningAccessPolicy` 统一判定企划可见性、管理者权限与打回权限 |
| 用户摘要与头像 | `service/user/UserSummaryResolver` 批量查询用户并附带 `ImageResizePreset.AVATAR`（64×64）头像链接，返回 `UserSummaryBO` |
| 分页结果转换 | `common/util/PageResults` 统一转换 MyBatis Plus `Page` 与 `PageResultBO` |

## 项目中不具备的基础设施（如需使用需从零搭建）

- 消息队列

## 授权模型

当前业务授权使用 `organization_member.org_role` 和管理员的 `admin.role`，控制器通过 `@PreAuthorize` 校验组织角色。`role`、`permission`、`role_permission`、`user_role` 表及对应生成代码属于冻结的历史 RBAC 模型，不参与登录、鉴权或权限查询；新增授权需求应先完成模型迁移决策，再解除冻结。

## Pull Request

生成 pull request 消息必须参考 docs/pull_request_template.md 的格式

### PR 提交后 CI 检查流程（必须执行）

提交 PR 后，**必须**执行以下闭环流程，直到 CI 全部通过且结果满意：

1. **检查 CI 状态**：提交 PR 后，检查是否有 CI 流水线正在运行
2. **等待 CI 完成**：等待所有 CI 任务执行完毕，获取最终结果
3. **分析并修复**：根据 CI 结果进行迭代优化，直到结果满意

CI 中包含以下检查项（未全部通过或未在 PR 正文逐项说明结果，不得合并）：

| 检查项 | 说明 | 处理方式 |
|---|---|---|
| `All Tests / api-test` | 全量单元测试（含 ArchUnit 与 `TestHygieneRulesTest`）+ 真实 MariaDB/Redis API 与 Mapper 测试 | 根据失败用例定位并修复代码或测试 |
| `All Tests / openapi-diff` | 基于 `oasdiff` 校验接口契约破坏性变更并输出接口变更清单 | 存在 Breaking Change 时修复或附上前端同步 PR 说明 |
| `Blackbox E2E / blackbox-e2e` | 启动真实 Docker 全栈容器运行核心业务闭环黑盒验收 | 修复容器化配置、迁移或端到端链路故障 |
| `DB Migration Rehearsal` | 基于上一发布标签与存量夹具数据演练 DDL 升级、二次幂等与读写兼容性（改表/迁移时触发） | 修复破坏性 DDL 或非幂等数据迁移 |
| `DeepSource` | 静态代码分析与 JaCoCo 测试覆盖率检查（`Java` / `Test coverage` 等） | 使用 `deepsource` skill 分析；覆盖率未达标优先删除冗余防御分支或补真实业务场景测试，禁止硬凑无业务意义的 Mock 测试 |
| `OpenCode Review` | AI 代码与对抗式测试有效性审查 | 根据代码缺陷与测试漏测/弱断言审查意见迭代优化 |

**迭代规则**：
- 每次修复后重新推送代码，触发新一轮 CI
- 重复「等待 → 分析 → 修复」循环，直到所有检查项通过
- DeepSource 问题可使用 `/deepsource` 获取详细的 issues、漏洞和代码质量报告进行针对性修复
- 对于误报或无需修复的问题，需在 PR 中说明原因

## 测试

### 业务场景驱动的四步测试流程（强制）

禁止顺着已写好的 `if-else` 分支凑数写测试，所有需求开发与 Bug 修复必须遵循「**规格先行 → 红绿实现 → 独立对抗审计 → 全门禁闭环**」流程：

1. **规格先行（Spec-to-Test Matrix）**：编码前先从业务需求（需求基线 / Issue 原案例）提炼 4 类必测业务契约，明确各自落入的测试层级：
   - **前置与权限隔离**：认证边界、跨组织（`X-Org-Id`）隔离、组织角色/企划负责人越权拒绝；
   - **状态与数据不变量**：操作后哪些落库状态必须改变、哪些关联数据（如历史提交版本、其他租户记录）绝对不能被破坏；
   - **失败与拒绝语义**：非法状态流转、业务前置不满足时返回的明确 `ResultCode` 且事务完整回滚；
   - **并发与幂等边界**：写操作在并发抢占、锁竞争或相同幂等键重放/冲突下的最终一致性。
2. **红绿实现（Red-Green）**：
   - **Bug 修复**：必须先按报告者原端别与原数据构造失败测试（先见红灯），再改业务代码变绿，并排查补齐同类入口；
   - **新功能开发**：测试代码与业务代码在同一 PR 中同步提交，不接受「先合业务代码，后补测试」。
3. **三层测试职责与反作弊禁区**（由 `TestHygieneRulesTest` 字节码守门强制拦截）：

   | 层级 | 专属职责（必须测什么） | 明确禁区（严禁测什么） | 运行命令 |
   |---|---|---|---|
   | **单元测试** | `usecase/`、`service/`、`infra/`、`common/` 的纯业务规则、复杂状态机、多条件计算及外部 IO 失败降级 | 禁测纯透传 CRUD 与 Getter/Setter；禁止启动 `@SpringBootTest`；禁止为刷覆盖率硬塞上游已拦截的不可能 `null` 入参 | `./mvnw -pl app -am test` |
   | **API / 数据层测试** | 真实 MariaDB + Redis 下的 HTTP 路由、鉴权隔离、事务落库、并发锁竞争及复杂 Mapper SQL 语义 | 禁止在 `api/` 包内调用 `Mockito.mock(...)` 混写纯内存单测；禁止只测 Happy Path 或只断言 HTTP 200 | `task test-docker` / `-Papi-test` |
   | **黑盒 E2E 测试** | 真实 Docker 镜像 + Atlas 迁移 + 预签名上传 + 任务状态机 + OpenAPI 幂等核心黄金主干道（`devops/e2e/blackbox-e2e.py`） | 禁止在黑盒脚本中穷举细碎表单校验；涉及核心黄金主干道协议变更时同步维护黑盒脚本 | `python3 devops/e2e/blackbox-e2e.py` |

4. **覆盖率反作弊铁律**：
   - 覆盖率仅作「漏测报警器」。当 `DeepSource: Test coverage` 提示未覆盖分支时，**若属于真实业务边界则从调用方视角补充业务测试；若属于违反「信任 Controller 预处理入参」的冗余防御性死分支，直接删除该冗余代码**；
   - 严禁新建 `*CoverageTest` / `*CoverageApiTest` 拼盘类，严禁提交 `@Disabled` 脚本或无断言空壳测试（`TestHygieneRulesTest` 编译期直接阻断）。
5. **独立上下文对抗式测试审计**：
   - 写业务代码的同一 Agent 会话不得自评「测试已充分」；打开 PR 前（或重大改动合并前）应启动独立只读 Subagent（仅投喂需求说明、`git diff` 与测试代码），按变异思维核查：「删掉核心状态更新或权限注解后，现有测试是否必然爆红？」并在 PR 正文如实填写测试矩阵与全量 CI 检查结果。

### 单元测试

编写单元测试需要遵循 [`docs/unit_test.md`](docs/unit_test.md) 文档。

### API 测试

编写 API 与数据层测试需要遵循 [`docs/api_test_standard.md`](docs/api_test_standard.md) 文档。
