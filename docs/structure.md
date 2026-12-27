# 目录结构

## 模块结构

```
longlian-oa-backend/
├── common/          # 公共模块：纯枚举与注解
├── generator/       # 代码生成器模块
└── app/             # 主应用模块
```

## app 模块总览

`app/` 是可运行的 Spring Boot 主应用模块。以下路径均相对后端仓库根目录；Java 包内路径相对 `app/src/main/java/online/longlian/app/`。

```text
app/                                   # 主应用的构建、生产源码与测试
├── pom.xml                            # 应用依赖、打包与测试构建配置
└── src/                               # 源码与资源
    ├── main/                          # 随应用构建的生产内容
    │   ├── java/                      # Java 源码根目录
    │   │   └── online/longlian/app/    # 应用根包，online/longlian 为命名空间
    │   │       ├── AppApplication.java # Spring Boot 应用启动入口
    │   │       ├── common/            # 应用公共基础设施
    │   │       ├── controller/        # 按端别组织的 HTTP & OpenAPI 入口
    │   │       ├── usecase/           # 跨模块编排与页面级聚合视图
    │   │       ├── service/           # 单一业务域核心实现
    │   │       ├── infra/             # 与业务无关的纯技术基础设施
    │   │       ├── mapper/            # 数据访问接口
    │   │       ├── pojo/              # 实体、请求、响应和业务对象
    │   │       ├── mcp/               # MCP 工具入口
    │   │       └── scheduled/         # 定时任务调度核心与任务入口
    │   └── resources/                 # 运行配置、SQL 映射与邮件模板
    └── test/                          # 测试内容，不随生产应用发布
        ├── java/online/longlian/app/   # 测试根包，按测试对象与类型分包
        └── resources/                 # 测试配置与 Spring 测试扩展注册
```

`app/common/` Java 包属于主应用内部基础设施，与仓库根目录的 `common/` Maven 公共模块不同。Controller、UseCase、Service、Infra、Mapper 是处理请求的单向依赖分层；POJO 承载各层数据，公共基础设施为各层提供运行支持。

典型请求经过认证过滤器、会话参数解析与组织范围校验后，由 Controller 接收 DTO、调用 UseCase（跨模块编排/聚合视图）或直达 Service（简单单域 CRUD），业务层使用 BO 表达业务输入与结果并通过 Mapper 访问 Entity，纯技术能力由 Infra 提供；Controller 将结果转换为 VO，由响应处理器统一包装。具体规范见 [项目规范](standard.md)。

## Controller 层

`controller/` 是 HTTP 与 OpenAPI 入口层，负责路由、参数绑定与校验、权限声明、DTO/BO/VO 转换和服务调用；业务规则放在 UseCase / Service。各端目录直接存放控制器；其中 `controller/open/` 是单一端别（OpenAPI）裁剪面，同包内的 `Open*Service` 仅服务同包控制器，直接接收标量参数或 `pojo/dto/open/` 并直接组装返回 `pojo/vo/open/`（含 `OpenPageVO`），不为同包内单向调用双写 1:1 影子 BO。

| 目录 | 说明 |
|------|------|
| `controller/admin/` | 管理端接口（含定时任务手动触发） |
| `controller/app/` | 用户端接口 |
| `controller/orgadmin/` | 组织管理端接口 |
| `controller/common/` | 通用接口（文件上传等） |
| `controller/open/` | OpenAPI 入口及同包 `Open*Service` 响应裁剪辅助类（单一端别裁剪面，直收标量/`Open*DTO`、直出 `Open*VO`/`OpenPageVO`，不建同包 1:1 影子 BO） |

## 业务与基础设施分层（`usecase / service / infra`）

业务与技术代码遵循 **`usecase / service / infra` 轻量三层单向依赖**：
- 仅对存在多实现或策略/回调扩展点的组件定义接口（`StorageService`、`OTPStrategyService`、`NotificationService`、`OutboxHandler`）；单一实现的业务类直接作为具体类放在域根，不再建立 `impl/` 子包。
- `service/` 禁止反向依赖 `usecase/`，`infra/` 零业务依赖。

### UseCase 层（`usecase/`）

承载跨模块编排与页面级聚合视图，不含端别概念，只向下依赖 `service/`、`infra/` 与只读 `mapper/`：

```text
usecase/
├── orgfile/          # 组织文件树浏览、下载展开与批量弃置（OrgFileService + Browse/Download/DiscardHandler + TreeSupport）
├── taskplaza/        # 任务广场缺人分组聚合视图（TaskPlazaService、TaskPlazaAssembler）
├── mytask/           # 我的待办与组员已接取任务负载（MyTaskService、ClaimedTaskLoadService）
├── workshop/         # 个人工坊聚合视图与企划加入/退出编排（ProjectWorkshopService、WorkshopAssembler 等）
├── deletion/         # 企划/项目删除申请与审核编排（DeletionRequestService）
└── notification/     # 站内通知、来源解析、审核通知发布与邮件 Outbox 投递编排
    └── spec/         # 各协作通知类型的策略实现（CollaborationNotificationSpec）与公共查询支持
```

### Service 层（`service/`）

按业务域组织单一领域的核心规则与不变量，无端别目录撕裂：

```text
service/
├── project/                  # 企划核心（ProjectService、ProjectAttachmentService、PlanningAccessPolicy 等）
│   ├── admin/                # 组织管理侧企划管理（OrgAdminProjectService、OrgAdminProjectAssembler、OrgAdminProjectQueryBuilder）
│   └── type/                 # 企划类型与自定义表单（ProjectTypeService、ProjectTypeCustomFormService、ProjectTypePresetFieldService）
├── workflow/                 # 工作流核心域
│   ├── basetask/             # 原子任务维护与查询（BaseTaskService）
│   ├── template/             # 流程模板及节点维护（TaskTemplateService）
│   │   └── option/           # 创建项目可用的流程模板选项（TaskTemplateOptionService）
│   ├── item/                 # 项目生命周期（ItemService）
│   ├── flow/                 # 项目任务流初始化、查询与编辑（ItemTaskFlowService、ItemTaskFlowInitializer、ItemTaskFlowEditor）
│   └── task/                 # 任务实例读写与状态机（TaskInstanceService + Query/Draft/CommandHandler + ReadSupport + MutationSupport）
│       ├── stage/            # 任务阶段前置判定与槽位计算（SlotLabels、StageUnlockPolicy）
│       └── form/             # 任务表单契约与校验
├── organization/             # 跨端组织成员关系与提交统计（OrganizationMembershipService、MemberSubmissionStatisticsService）
│   ├── profile/              # 当前组织信息维护（OrgAdminOrganizationService）
│   ├── member/               # 组织成员、入组审核、邀请码与提交统计（OrganizationMemberService）
│   ├── presetfield/          # 组织预设字段维护（OrganizationPresetFieldService）
│   ├── presettag/            # 组织预设标签维护（OrganizationPresetTagService）
│   └── site/                 # 组织站点导航维护与查询（OrganizationSiteService）
├── user/                     # 用户资料、安全与邀请注册（UserService + Profile/Security/OnboardingHandler + UserSummaryResolver）
├── auth/                     # 令牌黑名单、刷新会话存储与 OpenAPI Key（TokenBlacklistService、RefreshSessionStore、OpenApiKeyService）
│   ├── session/              # 用户登录、登出与刷新会话（SessionService）
│   └── admin/                # 平台管理员登录与会话（AdminSessionService）
├── admin/                    # 纯平台管理域
│   ├── account/              # 平台管理员账号维护（AdminManagementService）
│   ├── organization/         # 平台侧组织管理（OrganizationService）
│   └── storage/              # 平台侧存储用量统计（StorageStatsService）
└── productrelease/           # 产品版本发布（ProductReleaseService）
```

### Infra 层（`infra/`）

与业务无关的纯技术基础设施，供上层任意复用：

```text
infra/
├── storage/          # 文件存储策略（StorageService：CosStorageService 按配置按需注册、Local/Null）、ResourceService、URL 签名与清理
├── outbox/           # 事务外异步投递引擎（OutboxService、OutboxHandler 接口）
├── idempotency/      # 平台级写请求幂等（IdempotencyService、OpenWriteCommandService）
├── ratelimit/        # 限流器（OpenApiRateLimitService）
├── mail/             # 邮件投递与 SMTP 热连接复用（SmtpMailClient、NotificationService 接口：Email/Null）
├── otp/              # 验证码与邀请码策略（OTPStrategyService 接口、OneTimePasswordService）
├── lock/             # 统一分布式锁封装（LockService，基于 RedissonClient）
├── captcha/          # 人机验证
├── audit/            # 操作日志记录
├── scheduled/        # 定时任务执行日志（ScheduledTaskLogService）
└── system/           # 系统基础信息（SystemInfoService）
```

## POJO 层

根包为 `app/src/main/java/online/longlian/app/pojo/`，按对象职责分为以下目录。DTO、VO 按端别分包；BO 按业务域分包，与 `service/` / `usecase/` 对应。

```text
pojo/
├── entity/                 # 数据库实体，按表生成
├── dto/                    # HTTP 请求对象
│   ├── admin/              # 平台管理端请求
│   ├── app/                # 用户端请求
│   ├── orgadmin/           # 组织管理端请求
│   ├── open/               # OpenAPI 请求
│   └── common/             # 分页、状态、文件等公共请求对象
├── vo/                     # HTTP 响应对象
│   ├── admin/              # 平台管理端响应
│   ├── app/                # 用户端响应
│   ├── orgadmin/           # 组织管理端响应
│   ├── open/               # OpenAPI 响应
│   └── common/             # 分页、文件资源、系统信息、邀请码及跨端
│                           # 共用的企划类型自定义字段响应
└── bo/                     # 业务入参、结果和业务数据结构（按业务域组织）
    ├── project/            # 企划、附件、成员与进度（含 admin/、type/、workshop/）
    ├── workflow/           # 工作流（basetask/、template/、template/option/、item/、flow/、task/、mytask/、plaza/）
    ├── organization/       # 组织信息、成员、预设字段、预设标签、站点导航、组织文件（member/、presetfield/、presettag/、site/、file/）
    ├── user/               # 用户资料、配置及所属组织信息
    ├── auth/               # 登录、登出与刷新会话
    ├── notification/       # 通知创建、来源解析和已读状态
    ├── deletion/           # 跨端删除申请
    ├── productrelease/     # 跨端产品发布
    ├── admin/              # 平台管理业务对象
    ├── open/               # 跨包共享的 OpenAPI 基础设施与密钥 BO（幂等、API Key、游标），不存放 controller/open/ 同包影子 BO
    └── common/             # 跨端共享对象，含分页、用户摘要（UserSummaryBO）、组织成员、
                            # 资源、会话、验证码、调度定义及任务表单
```

### 对象职责与命名

| 类型 | 用途 | 命名示例 |
|------|------|----------|
| Entity | 数据库表映射，不直接作为 HTTP 响应返回 | `Project`、`TaskInstance` |
| DTO | Controller 接收的请求参数或请求体 | `ProjectCreateDTO`、`PageRequestDTO` |
| VO | Controller 返回的展示数据 | `ProjectDetailInfoVO`、`TaskDraftVO` |
| 入参 BO | Service 调用参数 | `ProjectCreateParamsBO`、`TaskFlowNodeDeleteParamsBO` |
| 结果 BO | Service 返回的业务结果 | `DefaultOrganizationResultBO`、`TaskFormValuesResultBO` |
| 业务结构 BO | 业务字段、状态或定义等组成对象 | `TaskFormFieldBO`、`ScheduledTaskDefinitionBO` |

- 名称应包含足够的业务含义，再使用 `DTO`、`VO` 或 `BO` 后缀；Service 入参和结果分别使用 `ParamsBO`、`ResultBO`。不将组成对象机械命名为入参或结果。
- `service/` 与 `usecase/` 的方法签名只使用 `ParamsBO`、`ResultBO` 和本层业务结构 BO，不使用 VO；HTTP 端点返回 VO 时，由 Controller 把结果 BO 转换为 VO。分页在 Service 使用 `PageResultBO`，在 Controller 使用 `PageResultVO`。
- **单一端别裁剪面例外（精简标杆）**：位于 `controller/open/` 的同包 `Open*Service` 属于入口层裁剪辅助类，不属于通用领域 `service/`；它们只被同包 `Open*Controller` 调用，直接接收标量参数或 `Open*DTO` 并直接返回 `Open*VO` / `OpenPageVO`，消除同包内 `DTO → ParamsBO → BO → VO` 的 1:1 影子拷贝。跨包被 `infra/idempotency/`、`service/auth/`、`controller/app/`、`common/util/` 等外部模块引用的对象（`Idempotency*`、`OpenApiKey*`、`OpenCursorBO`）仍保留在 `pojo/bo/open/`。
- Mapper 的查询结果只返回实体或 BO，不直接产出端别 VO。
- VO 按提供该接口的端别存放；被多个端别使用的响应放入 `vo/common`，不在端别包中保留同名副本。

### 注解约定

- 可写对象统一使用 `@Data @NoArgsConstructor @AllArgsConstructor @Builder`；VO 额外声明类级 `@Schema`，DTO 使用 `@Data @Schema`。不可变对象可以使用 `@Value @Builder` 或 `@Getter` 加 final 字段，但仍应与同包对象保持同一风格。
- 不因历史写法差异批量补注解；新增或改动对象时按上述口径，避免在同一包内新增第三种签名。
- VO 中需要按字符串输出的 Long 型 ID 使用 `@JsonLongIdString`（仅影响序列化）。请求 DTO 不标该注解，Jackson 和 Spring 都能把字符串或数字绑定为 Long。
- VO 的类级与字段级 `@Schema` 同时提供；DTO 的类级 `@Schema` 和每个请求字段的说明同样补齐。BO 不带 `@Schema`，不进入接口文档。
- 需要显式输出 null 的响应（如通知来源、当前产品版本）才使用 `@JsonInclude(JsonInclude.Include.ALWAYS)`，该设置只用于前端依赖固定键集合的契约，不作为通用默认。
- 使用能区分用途的最短业务名称，不重复堆叠端别、父对象和动作。例如 `TaskFlowNodeDeleteParamsBO` 表示删除任务流节点所需参数，避免 `RemovedParamsBO` 这类无法独立说明业务的名称。
- 文件名与顶层类型名一致，包声明与文件目录一致。端别由所属包表达；只有区分业务确有需要时才加入类名。
- `class` 和 `record` 都是对象的实现形式，按用途选择并沿用所在业务的风格；不建立 `record` 包，也不因使用 `record` 而省略职责后缀。
- Entity 由 `generator` 根据数据库生成，保留表对应的实体名称，不增加 `BO` 或 `Entity` 后缀，不直接修改生成实体。数据库变更流程见 [项目规范](standard.md)。

### 嵌套类型与对象归属

- 仅用于某个入参或响应的组成类型，可以保留为嵌套类型，但仍需具有明确的业务名称和对应后缀。例如 `ItemTaskFlowUpdateParamsBO.TaskFlowNodeParamsBO`、`TaskInstanceDetailVO.TaskAssigneeVO`。
- 多态响应的接口及实现采用相同职责后缀，例如 `TaskDisplayFieldVO`、`TaskTextFieldVO`、`TaskFileFieldVO`；相关类型引用和 OpenAPI Schema 声明需要一起维护。
- 跨 Service 边界传递的业务数据对象放入 `pojo/bo/`。例如组织成员服务的 `DefaultOrganizationResultBO`、`OrganizationMemberProfileResultBO` 和 `OrganizationMemberDetailsResultBO` 位于 `bo/common/`。
- 实现内部的缓存记录、投递载荷、私有计算结构可以跟随实现存放，不为了统一后缀全部搬入 POJO。对象是否属于 BO 由业务用途决定。
- 优先放入实际所属端别或业务包；`common` 用于跨端共享契约，不作为无法确定归属时的默认目录。新增业务子包时，须同步维护使用方引用和本文目录说明。
- `bo/app` 和 `bo/orgadmin` 的对象放在对应业务子包，不继续向端别根包平铺文件。跨业务引用使用明确的类型导入；拆包时同时检查原先无需导入的同包类型和通配符导入。
- 重命名应同步 Java 引用、测试、Mapper XML 中的完整类名及相关配置。类型改名不应顺带改变字段名、JSON 结构、校验规则或业务行为；调整后编译生产与测试源码，并运行受影响的现有测试。

更完整的分层与数据库规则见 [项目规范](standard.md)。

## Mapper 层

Mapper 接口位于 `app/src/main/java/online/longlian/app/mapper/`，XML 只放在 `app/src/main/resources/mapper/`，文件名与接口同名。每个 Mapper 对应一个实体，统一使用 `@Mapper` 和 `extends BaseMapper<Entity>`。

- 所有数据库操作收敛在 Mapper 层实现，由 Service 层调用语义化的 Mapper 方法；常规筛选、排序、分页、计数和条件更新优先在 Mapper 接口的 `default` 方法中通过 `LambdaQueryWrapper` / `LambdaUpdateWrapper` 调用 `BaseMapper`，不写 SQL 注解或 XML。Service 层禁止继承 `ServiceImpl` / `IService`，也不得直接构造 Wrapper。
- 仅当 Wrapper 无法表达时才使用注解或 XML，例如多表关联、窗口函数、JSON 函数、批量 CASE 更新、upsert 或需要包含软删记录。多 statement 或较长 SQL 放 XML，单条较短 SQL 可用注解；同一方法只保留一种实现。
- 使用注解或 XML 时，在方法注释或 SQL 旁用中文说明不能使用 Wrapper 的原因；参数统一使用 `@Param` 和 `#{}` 绑定，禁止 `${}` 拼接外部输入。
- XML 语句 id 与接口方法一一对应；仅在存在自定义 XML SQL 时维护对应 XML 文件（生成器默认关闭空 XML 生成），删除接口方法时同步删除对应语句，若文件已无语句则一并删除。
- Mapper 只读写本实体对应的表。需要其他领域的数据时由所属 Service 提供，不在调用方 Mapper 中拼接对方表。
- 分页优先使用 MyBatis Plus 的 `Page` 参数；聚合查询无法套用分页插件时，手工分页统一写成 `LIMIT #{size} OFFSET #{offset}`。

## 公共基础设施

`common/` 按技术职责分包，为接口、业务服务和数据访问提供统一支持；不在这里集中存放业务域实现。当前各子包直接存放类，没有更深的子目录。

| 目录 | 职责与现有示例 |
|------|----------------|
| `common/annotation/` | 会话注入、响应包装及序列化标记，如 `UserSession`、`NotWrap`、`JsonLongIdString` |
| `common/config/` | Spring 配置与组件注册，包括安全、MVC、MyBatis、Redis、异步执行及调度 |
| `common/constants/` | 安全、Redis、正则及邀请码等常量 |
| `common/enumeration/` | 应用侧角色、排序、任务视图与通知类型等枚举 |
| `common/exception/` | 统一业务异常 `AppException` |
| `common/filter/` | 请求过滤链中的 JWT 认证与 TraceId 处理 |
| `common/handler/` | 异常与认证失败处理、响应包装，以及枚举数据库类型转换 |
| `common/interceptor/` | MVC 组织范围校验拦截器 `OrganizationScopeInterceptor` |
| `common/mybatis/` | MyBatis 分页扩展 `OffsetPage` |
| `common/properties/` | 应用、存储、邮件投递与跨域等类型化配置属性 |
| `common/resolver/` | 控制器会话参数解析及会话上下文定义 |
| `common/result/` | 统一返回体 `Result` 与结果码 `ResultCode` |
| `common/security/` | 用户与管理员认证策略、认证主体与用户详情、组织作用域、认证异常与当前用户上下文 |
| `common/util/` | JWT、随机码、TraceId 和下载文件名等工具 |

## MCP 入口

`mcp/` 直接存放 MCP 工具类，目前只有 `PingTools`，通过 `@McpTool` 暴露 `ping` 连通性检查，返回 `pong`。本目录是工具协议入口；当前检查不读写业务数据。

## 定时任务

`scheduled/` 存放调度契约和引擎，`scheduled/task/` 存放具体任务入口；业务能力由对应 Service 提供。它与 `infra/scheduled/` 的日志服务职责不同。

| 路径 | 说明 |
|------|------|
| `scheduled/ScheduledTask.java` | 任务接口，所有定时任务实现此接口 |
| `scheduled/ScheduledTaskEngine.java` | 调度引擎，启动时扫描所有 ScheduledTask Bean 并注册 cron 任务 |
| `scheduled/task/` | 任务实现目录（如 HeartbeatTask） |
| `infra/scheduled/` | 任务日志服务 |
| `controller/admin/ScheduledTaskController.java` | 手动触发定时任务 API |
| `pojo/bo/common/ScheduledTaskDefinitionBO.java` | 任务定义 BO |
| `pojo/entity/ScheduledTaskLog.java` | 任务执行日志实体 |

## 运行资源

`app/src/main/resources/` 是应用运行时的类路径资源根目录。

| 路径 | 职责 |
|------|------|
| `application.properties` | 应用基础属性配置 |
| `application.yml.example` | 部署配置示例 |
| `application-dev.yml`、`application-local.yml` | 对应环境的配置文件 |
| `logback-spring.xml` | 日志输出配置 |
| `mapper/` | 仅存放含自定义 SQL 的 MyBatis XML 映射，文件与 Java Mapper 接口同名，当前直接平铺存放 |
| `templates/` | 邮件 HTML 模板，当前包含验证码与站内通知邮件模板 |

## 测试目录

`app/src/test/java/online/longlian/app/` 是测试根包。`online/longlian/app` 与生产包共享命名空间；下面按测试对象或测试类型组织。

| 目录 | 职责与下层组织 |
|------|----------------|
| `api/` | HTTP API 集成测试；`admin/`、`app/`、`orgadmin/`、`common/` 按端别组织，`mcp/`、`notification/`、`session/` 验证对应协议或场景，`util/` 提供测试辅助设施 |
| `arch/` | ArchUnit 架构守门测试（`ArchitectureRulesTest`），见 [架构门禁说明](architecture-gates.md) |
| `controller/` | 控制器层测试，下分 `admin/`、`app/`、`orgadmin/`、`open/`、`common/` |
| `usecase/` | 跨模块编排与聚合视图测试，按用例域对应生产目录组织 |
| `service/` | 业务服务测试，按业务域对应生产目录组织 |
| `infra/` | 纯技术基础设施测试，按技术域对应生产目录组织 |
| `common/` | 公共基础设施测试，下分 `annotation/`、`config/`、`constants/`、`filter/`、`handler/`、`interceptor/`、`security/`、`util/`、`validation/`；测试包不要求与生产目录完全对称 |
| `pojo/` | 数据对象测试；`bo/common/` 验证共享业务对象，`dto/app/` 验证用户端请求对象 |
| `mcp/` | MCP 工具类测试 |
| `scheduled/task/` | 具体定时任务测试 |

`app/src/test/resources/` 存放 `application-test.yml` 测试环境配置；其下 `META-INF/spring.factories` 注册 Spring 测试执行监听器。单元测试、API 测试与架构门禁规则分别见 [单元测试规范](unit_test.md)、[API 测试规范](api_test_standard.md) 和 [架构门禁说明](architecture-gates.md)。

## 数据库

数据库使用 Atlas 声明式管理，文件位于根目录 `db/`

- 期望状态：`db/schema.sql`（唯一真实来源）
- CI 脚本：`db/migrate.sh`
- 开发文档：`db/DEVELOPMENT.md`

主要表结构：
- **用户与授权**: user；当前授权使用 organization_member.org_role 与 admin.role。permission、role、role_permission、user_role 属于冻结的历史 RBAC 模型，不参与当前鉴权
- **Organization**: organization, organization_member, group_application
- **OTP**: one_time_password, email_verify_otp, organization_create_otp, organization_join_otp
- **Project/Work**: project, project_type, item, base_task, task_template, task_template_node, item_task_flow, item_task_node, task_instance, task_submission, user_operation_log, project_workshop
- **Resource**: resource
- **Admin**: admin, token_blacklist
- **Scheduled**: scheduled_task_log
