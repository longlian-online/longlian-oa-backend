# 开放接口（OpenAPI）系统设计与契约文档

本文件说明白箱对外开放接口（`/open/v1/**`）的架构设计思路、安全与权限边界、认证/限流/幂等链路、数据模型与核心类职责、全局协议规范、全部 63 个开放接口的分域契约以及后续扩展开发准则。

---

## 一、设计目标与核心边界

开放接口面向外部自动化脚本、排期管线、AI 协作工具与消息平台机器人（如结合出站 Webhook 实现自动回查与驱动下游任务），在架构上确立四条刚性边界：

### 1. 契约层物理隔离与「只增不删」冻结纪律

- **版本化前缀**：所有开放接口统一挂载在 `/open/v1/**`，大版本显式体现在路径中；发生不兼容契约调整时启用新版本号，旧版本保留过渡期。
- **独立入口与裁剪面**：开放接口拥有独立的 `controller/open/`、`pojo/dto/open/` 与 `pojo/vo/open/`，**禁止**与站内 `/app/**`、`/orgadmin/**`、`/admin/**` 混用 Controller 或出入参模型，保证站内页面迭代不会破坏外部已接入客户端。
- **单一端别裁剪辅助类（无 1:1 影子 BO）**：`controller/open/` 同包内的 `Open*Service` 仅服务同包控制器，直接接收标量或 `Open*DTO`、直接组装返回 `Open*VO` / `OpenPageVO`，核心业务状态机与持久化则 100% 委托下层共享的 `usecase/` 与 `service/`。
- **自动化破坏性变更门禁**：对外 VO 字段遵循「只增不删、不改语义与类型」原则。每次构建由 `OpenApiExportApiTest` 导出 `openapi.json` / `openapi-open.json`，CI `openapi-diff` 任务通过 `oasdiff breaking --fail-on ERR` 与 `main` 基线比对，阻断任何破坏性契约变更。

### 2. 单密钥强绑定单组织

- 调用方仅需携带单一请求头 `X-Api-Key: oa_...`，无需会话 Cookie，且**禁止**携带 `Authorization: Bearer`（误带登录 JWT 访问 `/open/**` 直接返回 `ResultCode.UNAUTHORIZED_OPERATION (3)`）。
- 用户与组织上下文完全由服务端根据密钥散列解析并封装为 `OpenApiPrincipal`；`OrganizationScopeInterceptor` 对非 `UserDetailImpl` 自动短路，忽略任何外部传入的 `X-Org-Id`。
- 跨组织资源与物理不存在（或已软删除、所属企划已停用）的资源统一返回 `ResultCode.DATA_NOT_EXIT (6)`，不向外部泄露其他组织或资源的存在性。

### 3. 权限边界：排除后台管理面，按 RBAC 实时继承「企划代管」

- **排除后台与账户自管理面**：组织管理端（`/orgadmin/**`，含成员启停、角色权限、预制字段/标签/企划类型/流程模板管理、删除审批、组织协作概况）、系统管理端（`/admin/**`）、站点导航（`/app/sites`）以及登录会话与 OpenAPI 密钥自身的创建/吊销接口，一律不进入 `/open/v1/**`。
- **支持「企划代管」实时继承（`allowAdminOverride = true`）**：企划协作权限与站内保持一致，通过 `PlanningAccessPolicy` 实时校验密钥持有人在当前组织是否具备 `OrgPermission.PLANNING_OVERRIDE`（`org:planning-override`，含 `ORG_OWNER`），不缓存角色快照，授权与收回实时生效；仅拥有其他管理权限而无 `org:planning-override` 的管理员仍无权代管：
  - 所有企划级与项目级管理操作（编辑企划、删除或申请删除企划、转移负责人、读写工作流预设、增删企划附件、创建/改名/删除/申请删除/完结/重排项目、在线编辑项目任务流、指派任务、代理提交、非执行人本人撤销接取、非紧邻下一阶段执行人打回任务）允许**企划当前负责人（`project.leaderId == principal.userId()`）或具备 `org:planning-override` 权限的成员**调用；
  - 工坊阻塞巡检（`GET /open/v1/workshop/blockers`）默认使用 `scope = MINE`（仅查询本人负责的企划，兼容老客户端），具备 `org:planning-override` 权限时可显式传 `scope = ORG` 巡检全组织阻塞，响应返回 `canViewOrg` 与 `mine`；
  - 权限感知字段：`GET /open/v1/me` 返回 `hasPlanningOverride`，`GET /open/v1/projects`、`GET /open/v1/workshop/projects` 与 `GET /open/v1/projects/{projectId}` 返回 `canManage`；
  - **执行人本人边界不变**：任务正式提交（`/submit`）、重置（`/reset`）、草稿读写与转正式提交（`/draft`）仍严格仅限当前接取人本人。

### 4. 组织协作标准化：仅暴露与接受组织通用流程模板

- 外部自动化流水线围绕团队标准工序运行，不耦合成员私有的个人流程模板（`TaskTemplateScope.PERSONAL`）。
- `GET /open/v1/task-templates` 仅返回当前组织启用中的组织通用流程模板（`TaskTemplateScope.ORGANIZATION`）；
- `GET /open/v1/projects/{projectId}/workflow-preset` 若底层历史绑定了个人模板，开放面按未设置（`null`）过滤返回；
- `PUT /open/v1/projects/{projectId}/workflow-preset` 与 `POST /open/v1/projects/{projectId}/items` 若传入个人模板 ID，统一以 `ResultCode.PARAM_ERROR (2)` 拒绝。

---

## 二、总体架构与请求生命周期

```mermaid
sequenceDiagram
    autonumber
    actor Client as "外部客户端 / 自动化脚本"
    participant Trace as "TraceIdFilter"
    participant BodyCache as "OpenApiRequestBodyCachingFilter"
    participant Auth as "OpenApiKeyAuthFilter"
    participant KeySvc as "OpenApiKeyService"
    participant Rate as "OpenApiRateLimitService"
    participant Ctrl as "Open*Controller"
    participant Idem as "OpenWriteCommandService"
    participant Domain as "UseCase / Service"
    participant Advice as "ResultResponseBodyAdvice"

    Client->>Trace: HTTP 请求 (/open/v1/**, X-Api-Key, [X-Idempotency-Key])
    Trace->>BodyCache: 注入 X-Trace-Id
    BodyCache->>Auth: 写请求缓存字节体并计算 SHA-256 (BODY_HASH_ATTRIBUTE)
    Auth->>KeySvc: authenticate(apiKey) -> SHA-256 查 open_api_key + 校验组织与成员启用态
    KeySvc-->>Auth: OpenApiKeyAuthResultBO (keyId, userId, orgId)
    Auth->>Rate: checkAndAcquire(keyId) (Redisson RRateLimiter)
    alt 触发限流
        Rate-->>Auth: allowed = false, retryAfterSeconds
        Auth-->>Client: HTTP 200 + X-RateLimit-* + Retry-After + Result(code=12)
    else 放行
        Rate-->>Auth: allowed = true, limit, remaining
        Auth->>Auth: 写入 X-RateLimit-Limit / X-RateLimit-Remaining 响应头
        Auth->>Auth: 注入 OpenApiPrincipal (authority = OPEN_API) + 异步更新 last_used_at
        Auth->>Ctrl: 进入目标开放控制器
        alt 只读请求 (GET)
            Ctrl->>Domain: 调用查询能力 (组织隔离 + VO 字段裁剪)
            Domain-->>Ctrl: Open*VO / OpenPageVO
        else 写请求 (POST / PUT / PATCH / DELETE)
            Ctrl->>Idem: execute(IdempotencyCheckParamsBO, Supplier)
            alt 幂等命中 (同 key + method + path + bodyHash)
                Idem-->>Ctrl: 直接回放首次快照 VO
            else 幂等冲突 (同 key 但 method/path/bodyHash 不一致，或唯一索引并发冲突)
                Idem-->>Client: HTTP 200 + Result(code=13, OPEN_IDEMPOTENCY_CONFLICT)
            else 首次执行
                Idem->>Domain: 执行领域写操作 (allowAdminOverride = true，按 RBAC 校验企划代管)
                Domain-->>Idem: 业务返回 VO
                Idem->>Idem: 同事务写入 idempotency_record 快照
                Idem-->>Ctrl: 业务返回 VO
            end
        end
        Ctrl->>Advice: 自动包装为 Result<T> (@JsonLongIdString 序列化雪花 ID)
        Advice-->>Client: HTTP 200 + { code: 0, msg: "...", data: ... }
    end
```

---

## 三、数据存储、配置项与核心类职责

### 1. 数据表结构（`db/schema.sql`）

开放接口不冗余任何业务主表，所有业务数据与站内共享同一套表结构，仅维护两张凭证与工具表：

| 表名 | 职责 | 关键约束与生命周期 |
| --- | --- | --- |
| `open_api_key` | 存储按「用户 + 组织」签发的 OpenAPI 密钥元数据与散列 | `uk_open_api_key_hash (key_hash)`、`idx_open_api_key_org_user (org_id, user_id, status)`；明文 `oa_<随机串>` 仅创建时返回一次，库内仅存 SHA-256 十六进制散列；不冗余成员角色，每请求实时校验 `organization` 与 `organization_member` 启用状态；修改/重置登录密码时全量吊销该用户名下密钥 |
| `idempotency_record` | 平台级写请求幂等记录与首次响应快照表 | `uk_idempotency_key (source, caller_id, idempotency_key)`、`idx_idempotency_created (created_at)`；开放面 `source = OPEN_API(1)`、`caller_id = keyId`；响应快照超过 64 KB 时置 `snapshot_truncated = 1` 不落大正文；由 `IdempotencyRecordCleanupTask` 定时物理清理过期记录 |

### 2. 配置项（`OpenApiProperties`）

```yaml
longlian:
  open-api:
    max-keys-per-org: 2        # 每名成员在单个组织下最多同时持有的启用密钥数（创建时经分布式锁防并发超额）
    rate-limit-per-minute: 60  # 单个密钥每分钟请求配额上限
```

### 3. 核心类职责全景

| 分层 / 领域 | 核心类 | 职责说明 |
| --- | --- | --- |
| **安全与过滤链** | `common/filter/OpenApiKeyAuthFilter`<br>`common/filter/OpenApiRequestBodyCachingFilter`<br>`common/security/OpenApiPrincipal`<br>`common/config/SecurityConfig` | `/open/**` 专属请求体缓存与 SHA-256 摘要计算、密钥散列认证、按密钥限流头注入、`OPEN_API` 权限控制（`/open/**` 不入匿名白名单） |
| **密钥管理（站内设置面）** | `controller/app/OpenApiKeyController`<br>`service/auth/OpenApiKeyService`<br>`mapper/OpenApiKeyMapper` | 站内个人设置下按组织分组列表、分布式锁内创建密钥、主动吊销、密码变更连带吊销及 `@Async` 刷新 `last_used_at` |
| **限流与幂等基础设施** | `infra/ratelimit/OpenApiRateLimitService`<br>`infra/idempotency/IdempotencyService`<br>`infra/idempotency/OpenWriteCommandService`<br>`common/util/OpenIdempotencySupport`<br>`scheduled/task/IdempotencyRecordCleanupTask` | Redisson `RRateLimiter` 滑动窗口配额（Redis 故障按「Redis 仅加速」原则降级放行并告警）；写请求幂等校验、事务内快照持久化与保留期清理 |
| **游标与查询工具** | `common/util/OpenCursorCodec`<br>`common/util/OpenQuerySupport` | Base64URL 不透明复合游标（`v1:...`）编解码、页大小与时间水位参数规范化 |
| **域 A：身份与组织目录** | `OpenMeController` / `OpenMeService`<br>`OpenDirectoryController`<br>`OpenTaskTemplateController` | 身份自省、组织启用成员、组织预设字段、组织预设标签、基础任务及动态表单定义、组织通用流程模板目录 |
| **域 B：企划全生命周期** | `OpenProjectReadController` / `OpenProjectService`<br>`OpenProjectController`<br>`OpenProjectCommandController`<br>`OpenProjectLifecycleController`<br>`OpenProjectMemberService`<br>`service/project/ProjectMetadataCodec` | 企划列表/详情（结构化 `tags` 与 `customFields` 双向编解码）、企划类型与绑定字段规则、创建企划、`PUT` 全量编辑与 `PATCH` 局部合并编辑、删除/删除申请、转移负责人、加入/退出工坊、企划成员、工作流预设读写、企划附件增删查与读取链接签发 |
| **域 C：项目与任务流编排** | `OpenProjectItemLifecycleController`<br>`OpenProjectItemService`<br>`OpenItemFlowController`<br>`OpenItemFlowCommandController`<br>`usecase/deletion/DeletionTargetRenamedListener` | 项目列表、新建项目并初始化任务流、修改项目标题（同事务同步待审核删除申请 `target_title`）、删除/删除申请、标记完成、项目顺序查询与乐观并发重排、项目任务流查询与在线编辑 |
| **域 D：任务发现与协作** | `OpenTaskReadController` / `OpenTaskQueryService`<br>`OpenTaskCommandController` / `OpenTaskCommandService`<br>`OpenTaskCollaborationController`<br>`OpenMyTaskController` / `OpenMyTaskService`<br>`OpenMySubmissionController` / `OpenMySubmissionService`<br>`OpenTaskPlazaController` / `OpenTaskPlazaService` | 任务大厅与任务类型筛选、我的待办（含被打回信号）、我的提交历史、任务详情/历史版本/上一阶段交接备注、接取/放弃/指派/提交/代理提交/重置/打回、草稿读取/保存/转正式提交、任务附件读取链接签发 |
| **域 E：文件直传与分块** | `OpenFileController` / `OpenFileService` | 单文件预签名上传（`task_submit`/`project_attachment`/`cover`/`thumbnail`）及复用 `MultipartUploadService` 的大文件分块上传 `init`/`part-urls`/`complete`/`abort` |
| **域 F：工坊巡检与通知** | `OpenWorkshopController`<br>`OpenNotificationController` | 个人工坊企划游标查询、工坊阻塞巡检（默认 `MINE`，具备企划代管权限可切 `ORG`）、站内通知未读探测/游标列表/单条与全量标记已读 |

---

## 四、全局协议规范

### 1. 请求头、限流头与响应信封

- **认证请求头**：`X-Api-Key: oa_xxxxxxxxxxxxxxxxxxxxxxxx`（所有请求必传）。
- **幂等请求头**：`X-Idempotency-Key: <1..128 字符唯一键>`（所有 `POST`、`PUT`、`PATCH`、`DELETE` 写请求必传；缺失或超长返回 `code: 2`）。
- **限流与追踪响应头**：
  - `X-RateLimit-Limit`：当前窗口配额上限；
  - `X-RateLimit-Remaining`：当前窗口剩余次数；
  - `Retry-After`：触发限流（`code: 12`）时建议等待的秒数；
  - `X-Trace-Id`：全链路追踪标识。
- **统一响应信封**：所有业务成功与可预期业务异常均返回 **HTTP 200**，响应体统一为 `Result<T>`（`{ "code": 0, "msg": "...", "data": ... }`）：

| `code` | `ResultCode` 枚举 | 开放面触发语义 |
| --- | --- | --- |
| `0` | `SUCCESS` | 请求执行成功（或幂等键命中首次成功快照回放） |
| `1` | `UNAUTHORIZED` | `X-Api-Key` 缺失、格式无效、已吊销、密码已重置或成员/组织已被停用 |
| `2` | `PARAM_ERROR` | DTO 校验不通过、写请求缺 `X-Idempotency-Key`、游标非法、缺失企划必填自定义字段或传入了个人流程模板 |
| `3` | `UNAUTHORIZED_OPERATION` | 非企划负责人且无企划代管权限调用管理接口、无企划代管权限传 `scope=ORG`、非当前接取人操作草稿/提交，或误带 `Authorization: Bearer` 头 |
| `4` | `NOT_FOUND` | 请求路径不存在 |
| `5` | `OPERATION_FAIL` | 状态机或乐观并发冲突（如重复接取、前置阶段未完成、`expectedRevision` 或 `expectedItemIds` 失配、直接删除非空企划/有提交记录项目） |
| `6` | `DATA_NOT_EXIT` | 目标资源不存在、已删除或不属于当前密钥所在组织 |
| `8` | `FAIL` | 服务端内部未预期错误 |
| `12` | `OPEN_RATE_LIMITED` | 超出密钥每分钟调用配额 |
| `13` | `OPEN_IDEMPOTENCY_CONFLICT` | 同一 `X-Idempotency-Key` 跨路径或跨请求体复用，或相同幂等键的前序请求仍在并发事务中 |

### 2. ID 序列化、分页与并发控制约定

1. **64 位雪花 ID 全字符串化**：`pojo/vo/open/**` 中所有 `id`、`*Id`、`*Ids` 字段均使用 `String` 或标注 `@JsonLongIdString` + `@Schema(type = "string")`，由 `ArchitectureRulesTest#voIdFieldsShouldSerializeAsString` 强制校验；乐观锁版本号 `revision` 保持整型数值（`Long`）。
2. **不透明键集游标与增量水位**：
   - 游标分页统一入参 `cursor`（首页不传）、`limit`（默认 `50`，范围 `1..200`），统一响应 `OpenPageVO<T>`（`list`、`nextCursor`、`hasMore`）；
   - `GET /open/v1/projects`、`GET /open/v1/workshop/projects`、`GET /open/v1/projects/{projectId}/items`、`GET /open/v1/my-submissions` 支持 `updatedSince`（格式 `yyyy-MM-dd HH:mm:ss`）按更新时间增量同步；
   - `GET /open/v1/workshop/blockers` 因需在内存按企划聚合整企划实时阶段卡点与顶部四维统计卡片，采用 `pageNum` + `pageSize` 页码分页。
3. **乐观并发基线**：
   - 任务实例状态变更（`/assign`、`/abandon`、`/reject`）及在线任务流节点更新/删除（`PUT /open/v1/items/{itemId}/flow`）要求携带 `expectedRevision` / 节点 `revision`；
   - 项目手动重排（`PUT /open/v1/projects/{projectId}/items/order`）要求携带重排前完整有序 ID 列表 `expectedItemIds`。

---

## 五、全部 63 个开放接口分域契约详解

### 1. 域 A：身份与组织目录（8 个）

| # | 方法与路径 | Controller | 权限边界 | 请求入参 | 响应 VO | 核心说明 |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | `GET /open/v1/me` | `OpenMeController` | 组织成员 | 无 | `OpenMeVO` | 返回当前密钥绑定的 `userId`、`username`、`nickname`、`orgId`、`orgName`、`keyId`、`keyName` 与 `hasPlanningOverride` |
| 2 | `GET /open/v1/members` | `OpenDirectoryController` | 组织成员 | 无 | `List<OpenMemberOptionVO>` | 返回当前组织全部启用成员（不含邮箱与头像链接） |
| 3 | `GET /open/v1/projects/types` | `OpenProjectReadController` | 组织成员 | 无 | `List<OpenProjectTypeVO>` | 返回启用企划类型及关联的 `customFields`（`presetFieldId`、`name`、`required`） |
| 4 | `GET /open/v1/preset-fields` | `OpenDirectoryController` | 组织成员 | 无 | `List<OpenPresetFieldVO>` | 返回组织预设自定义字段字典 |
| 5 | `GET /open/v1/preset-tags` | `OpenDirectoryController` | 组织成员 | 无 | `List<OpenPresetTagVO>` | 返回组织预设标签字典（`id`、`name`、`color`、`priority`） |
| 6 | `GET /open/v1/base-tasks` | `OpenDirectoryController` | 组织成员 | 无 | `List<OpenBaseTaskOptionVO>` | 返回启用基础任务定义及解析后的 `submitFields` 表单快照 |
| 7 | `GET /open/v1/task-templates` | `OpenTaskTemplateController` | 组织成员 | 无 | `List<OpenTaskTemplateOptionVO>` | **仅返回启用中的组织通用模板**（含 `description` 与阶段节点） |
| 8 | `GET /open/v1/task-plaza/task-types` | `OpenTaskPlazaController` | 组织成员 | 无 | `List<OpenTaskTypeOptionVO>` | 返回当前任务大厅存在可接取任务的基础任务筛选项 |

### 2. 域 B：企划全生命周期（17 个）

**企划结构化元数据与 `PUT` / `PATCH` 设计说明**：
- 底层 `project.metadata` 存储 JSON 字符串（`{"tags":[...],"fields":[...]}`），开放面通过 `ProjectMetadataCodec` 自动完成与结构化 `tags: List<OpenProjectTagVO>`、`customFields: List<OpenProjectCustomFieldVO>` 的无损互转。
- `POST /open/v1/projects` 同时兼容结构化 `tags`/`customFields` 与历史遗留的 `metadata` 原始字符串，但若同时传入结构化字段与 `metadata` 则以 `PARAM_ERROR` 拒绝，防止语义歧义。
- `PUT /open/v1/projects/{projectId}` 执行**全量替换**（`title`、`alias`、`description`、`tags` 必填，`customFields` 缺省按空列表覆盖）；`PATCH /open/v1/projects/{projectId}` 执行**局部合并**（至少传入一个非空字段，未传字段严格保持库内原值，`tags` 与 `customFields` 独立与库内 `metadata` 合并，显式传 `[]` 仅清空对应数组；合并后的最终状态统一校验目标 `typeId` 的必填自定义字段）。

| # | 方法与路径 | Controller | 权限边界 | 请求入参 / DTO | 响应 VO | 核心说明 |
| --- | --- | --- | --- | --- | --- | --- |
| 9 | `GET /open/v1/projects` | `OpenProjectReadController` | 组织成员 | `OpenProjectListDTO` | `OpenPageVO<OpenProjectVO>` | `(updated_at, id)` 游标分页；支持 `keyword`、`status`、`typeId`、`onlyLeader`、`inWorkshop`、`updatedSince`，含 `canManage` |
| 10 | `POST /open/v1/projects` | `OpenProjectController` | 组织成员（幂等） | `OpenProjectCreateDTO` | `OpenResourceCreatedVO` | 新建企划，创建人自动成为 `leaderId` 并加入工坊，校验类型必填自定义字段 |
| 11 | `GET /open/v1/projects/{projectId}` | `OpenProjectReadController` | 组织成员 | 路径 `projectId` | `OpenProjectDetailVO` | 返回企划详情、结构化 `tags`/`customFields`、`leaderId`、`leader` 与 `canManage` 标识、`hasItems`、`inWorkshop` 及封面/缩略图只读链接 |
| 12 | `PUT /open/v1/projects/{projectId}` | `OpenProjectLifecycleController` | **负责人或企划代管**（幂等） | `OpenProjectUpdateDTO` | `void` | 全量编辑企划；标题变更同事务发布 `DeletionTargetRenamedEvent` 同步待审核删除申请标题快照 |
| 13 | `PATCH /open/v1/projects/{projectId}` | `OpenProjectLifecycleController` | **负责人或企划代管**（幂等） | `OpenProjectPatchDTO` | `void` | 局部合并编辑企划；严禁未传字段被默认值覆盖 |
| 14 | `DELETE /open/v1/projects/{projectId}` | `OpenProjectLifecycleController` | **负责人或企划代管**（幂等） | 路径 `projectId` | `void` | 直接软删除无项目的空企划；存在项目时拒绝 |
| 15 | `POST /open/v1/projects/{projectId}/deletion-requests` | `OpenProjectLifecycleController` | **负责人或企划代管**（幂等） | `OpenDeletionReasonDTO` | `void` | 为已有项目的企划提交删除审核申请 |
| 16 | `PUT /open/v1/projects/{projectId}/leader` | `OpenProjectLifecycleController` | **负责人或企划代管**（幂等） | `OpenProjectTransferLeaderDTO` | `void` | 转移负责人给本组织启用成员，自动加入工坊并发送通知 |
| 17 | `POST /open/v1/projects/{projectId}/workshop` | `OpenProjectLifecycleController` | 组织成员（幂等） | 路径 `projectId` | `void` | 将企划加入个人工坊（已加入时幂等成功） |
| 18 | `DELETE /open/v1/projects/{projectId}/workshop` | `OpenProjectLifecycleController` | 组织成员（幂等） | 路径 `projectId` | `void` | 将企划移出个人工坊（企划当前负责人不可退出） |
| 19 | `GET /open/v1/projects/{projectId}/members` | `OpenProjectReadController` | 组织成员 | `cursor`, `limit` | `OpenPageVO<OpenProjectMemberVO>` | 按 `userId` 键集游标分页，返回成员有效完成任务数与最近提交时间 |
| 20 | `GET /open/v1/projects/{projectId}/workflow-preset` | `OpenProjectReadController` | **负责人或企划代管** | 路径 `projectId` | `OpenProjectWorkflowPresetVO` | 读取工作流预设；停用项或非组织通用模板按未设置过滤 |
| 21 | `PUT /open/v1/projects/{projectId}/workflow-preset` | `OpenProjectCommandController` | **负责人或企划代管**（幂等） | `OpenProjectWorkflowPresetUpdateDTO` | `OpenProjectWorkflowPresetVO` | 全量更新企划默认组织通用模板与按 `baseTaskId` 的默认执行人 |
| 22 | `GET /open/v1/projects/{projectId}/attachments` | `OpenProjectReadController` | 组织成员 | 路径 `projectId` | `List<OpenProjectAttachmentVO>` | 查询企划参考附件列表（不含直出下载链接） |
| 23 | `POST /open/v1/projects/{projectId}/attachments` | `OpenProjectLifecycleController` | **负责人或企划代管**（幂等） | `OpenProjectAttachmentCreateDTO` | `OpenResourceCreatedVO` | 挂载已上传的 `project_attachment` 文件为企划附件（单企划上限 20 个） |
| 24 | `DELETE /open/v1/projects/{projectId}/attachments/{attachmentId}` | `OpenProjectLifecycleController` | **负责人或企划代管**（幂等） | 路径 `projectId`, `attachmentId` | `void` | 软删除指定企划附件 |
| 25 | `GET /open/v1/projects/{projectId}/attachments/{fileId}/read-url` | `OpenProjectReadController` | 组织成员 | 路径 `projectId`, `fileId` | `OpenReadUrlVO` | 按次签发企划附件短期只读下载链接 |

### 3. 域 C：项目与任务流编排（10 个）

| # | 方法与路径 | Controller | 权限边界 | 请求入参 / DTO | 响应 VO | 核心说明 |
| --- | --- | --- | --- | --- | --- | --- |
| 26 | `GET /open/v1/projects/{projectId}/items` | `OpenProjectReadController` | 组织成员 | `OpenProjectItemListDTO` | `OpenPageVO<OpenProjectItemVO>` | 游标分页查询项目；支持 `keyword`、`status`、`updatedSince`，含 `sort`、`progressPercent`、`currentNodeName`、`hasSubmissionRecord`、`completedAt` |
| 27 | `POST /open/v1/projects/{projectId}/items` | `OpenProjectCommandController` | **负责人或企划代管**（幂等） | `OpenProjectItemCreateDTO` | `OpenProjectItemCreatedVO` | 新建项目并生成任务流（仅接受组织通用模板或 `"0"` 自定义节点，显式传 `assigneeId` 不隐式回填预设） |
| 28 | `PUT /open/v1/projects/{projectId}/items/{itemId}` | `OpenProjectItemLifecycleController` | **负责人或企划代管**（幂等） | `OpenProjectItemUpdateDTO` | `void` | 修改项目标题（1～100 字），同事务同步 `PENDING` 删除申请 `target_title` |
| 29 | `DELETE /open/v1/projects/{projectId}/items/{itemId}` | `OpenProjectItemLifecycleController` | **负责人或企划代管**（幂等） | 路径 `projectId`, `itemId` | `void` | 直接软删除无任何历史提交记录的项目 |
| 30 | `POST /open/v1/projects/{projectId}/items/{itemId}/deletion-requests` | `OpenProjectItemLifecycleController` | **负责人或企划代管**（幂等） | `OpenDeletionReasonDTO` | `void` | 为存在历史提交记录的项目提交删除审核申请 |
| 31 | `POST /open/v1/projects/{projectId}/items/{itemId}/complete` | `OpenProjectItemLifecycleController` | **负责人或企划代管**（幂等） | 路径 `projectId`, `itemId` | `void` | 所有任务节点均 `COMPLETED` 后将项目标记为已完成（重复调用幂等保持原 `completedAt`） |
| 32 | `GET /open/v1/projects/{projectId}/items/order` | `OpenProjectItemLifecycleController` | **负责人或企划代管** | 路径 `projectId` | `List<OpenProjectItemOrderEntryVO>` | 查询企划下全部项目当前手动排序序列 |
| 33 | `PUT /open/v1/projects/{projectId}/items/order` | `OpenProjectItemLifecycleController` | **负责人或企划代管**（幂等） | `OpenProjectItemReorderDTO` | `void` | 校验 `expectedItemIds` 基线一致性后重排项目顺序 |
| 34 | `GET /open/v1/items/{itemId}/flow` | `OpenItemFlowController` | 组织成员 | 路径 `itemId` | `OpenItemFlowVO` | 查询项目完整任务流、项目状态、`hasSubmissionRecord`、各节点 `submitFields` 快照与 `revision` |
| 35 | `PUT /open/v1/items/{itemId}/flow` | `OpenItemFlowCommandController` | **负责人或企划代管**（幂等） | `OpenItemFlowUpdateDTO` | `void` | 在线增删改排项目任务流节点（既有节点与待删节点校验 `revision`；已完成节点锁死保护历史产物） |

### 4. 域 D：任务发现、执行与上下游协作（17 个）

| # | 方法与路径 | Controller | 权限边界 | 请求入参 / DTO | 响应 VO | 核心说明 |
| --- | --- | --- | --- | --- | --- | --- |
| 36 | `GET /open/v1/task-plaza` | `OpenTaskPlazaController` | 组织成员 | `OpenTaskPlazaListDTO` | `OpenPageVO<OpenPlazaProjectGroupVO>` | 按企划分组游标查询可接取任务；支持 `stageScope`（`ALL`/`CURRENT`）、`typeId`、`baseTaskId`、`keyword` |
| 37 | `GET /open/v1/my-tasks` | `OpenMyTaskController` | 组织成员 | `OpenMyTaskListDTO` | `OpenPageVO<OpenMyTaskVO>` | 游标查询我的待办；支持 `bucket`、`projectId`、`baseTaskId`，返回 `rejected` 被打回标记与阻塞前置槽位 |
| 38 | `GET /open/v1/my-submissions` | `OpenMySubmissionController` | 组织成员 | `OpenMySubmissionListDTO` | `OpenPageVO<OpenMySubmissionVO>` | 按任务实例聚合游标查询我的提交历史；支持 `keyword`、`updatedSince` |
| 39 | `GET /open/v1/tasks/{instanceId}/detail` | `OpenTaskReadController` | 组织成员 | 路径 `instanceId` | `OpenTaskDetailVO` | 返回任务摘要（含 `baseTaskId`、`submitFields`）、当前生效提交（含 `versionNo`、`handoverNote`）及仅当前接取人本人可见的 `draft` |
| 40 | `GET /open/v1/tasks/{instanceId}/submissions` | `OpenTaskReadController` | 组织成员 | 路径 `instanceId` | `List<OpenSubmissionVersionVO>` | 按版本号倒序返回全部提交记录（含版本 `status`、`reviewComment`、`reviewedAt`、`reviewer`、`handoverNote`） |
| 41 | `GET /open/v1/tasks/{instanceId}/handover-notes` | `OpenTaskCollaborationController` | **当前接取人** 或 **当前 `leaderId`** | 路径 `instanceId` | `List<OpenTaskHandoverNoteVO>` | 查询紧邻上一阶段各已完成并行槽位留给本阶段的交接备注 |
| 42 | `POST /open/v1/tasks/{instanceId}/claim` | `OpenTaskCommandController` | 组织成员（幂等） | 路径 `instanceId` | `OpenTaskClaimVO` | 接取 `PENDING` 任务；未在工坊时自动加入并返回 `autoJoinedProject` |
| 43 | `POST /open/v1/tasks/{instanceId}/abandon` | `OpenTaskCommandController` | **当前接取人 / 负责人 / 企划代管**（幂等） | `OpenTaskAbandonDTO` | `void` | 放弃任务或由负责人/代管人强制撤销指派，校验 `expectedRevision` |
| 44 | `POST /open/v1/tasks/{instanceId}/assign` | `OpenTaskCollaborationController` | **负责人或企划代管**（幂等） | `OpenTaskAssignDTO` | `OpenTaskClaimVO` | 将 `PENDING` 任务指派给本组织启用成员，校验 `expectedRevision` |
| 45 | `POST /open/v1/tasks/{instanceId}/submit` | `OpenTaskCommandController` | **当前接取人**（幂等） | `OpenTaskSubmitDTO` | `OpenTaskSubmitVO` | 正式提交已解锁任务（校验 `values`，可选携带 `handoverNote`，返回新 `versionNo`） |
| 46 | `POST /open/v1/tasks/{instanceId}/proxy-submit` | `OpenTaskCollaborationController` | **负责人或企划代管**（幂等） | `OpenTaskProxySubmitDTO` | `OpenTaskSubmitVO` | 负责人或代管人代理组织启用成员提交已解锁任务（支持可选补录时间 `submittedAt`） |
| 47 | `POST /open/v1/tasks/{instanceId}/reset` | `OpenTaskCollaborationController` | **原执行人本人**（幂等） | 路径 `instanceId` | `void` | 在下游阶段无已完成节点时主动撤回本人已完成提交（项目若已完成则自动重开） |
| 48 | `POST /open/v1/tasks/{instanceId}/reject` | `OpenTaskCollaborationController` | **紧邻下一阶段执行人 / 负责人 / 企划代管**（幂等） | `OpenTaskRejectDTO` | `void` | 校验 `expectedRevision` 并附必填 `reviewComment` 打回已完成任务，触发站内与邮件通知 |
| 49 | `GET /open/v1/tasks/{instanceId}/draft` | `OpenTaskCollaborationController` | **当前接取人** | 路径 `instanceId` | `OpenTaskDraftVO` | 读取本人暂存草稿字段与交接备注草稿 |
| 50 | `PUT /open/v1/tasks/{instanceId}/draft` | `OpenTaskCollaborationController` | **当前接取人**（幂等） | `OpenTaskSubmitDTO` | `void` | 保存或更新已解锁任务暂存草稿（允许未填完必填项） |
| 51 | `POST /open/v1/tasks/{instanceId}/draft/submit` | `OpenTaskCollaborationController` | **当前接取人**（幂等） | 路径 `instanceId` | `OpenTaskSubmitVO` | 将已保存草稿按正式提交规则校验并转为正式版本 |
| 52 | `GET /open/v1/tasks/{instanceId}/attachments/{fileId}/read-url` | `OpenTaskReadController` | 组织成员（草稿附件仅本人） | 路径 `instanceId`, `fileId` | `OpenReadUrlVO` | 按次签发任务生效提交、历史版本或本人草稿中的附件下载链接 |

### 5. 域 E：文件直传与分块上传（5 个）

开放端文件上传完整复用 `ResourceService` 与 `MultipartUploadService`（底层状态流转与 Redis 会话机制详见 [`docs/multipart-upload.md`](multipart-upload.md)），`bizType` 统一支持 `task_submit`、`project_attachment`、`cover`、`thumbnail`：

| # | 方法与路径 | Controller | 权限边界 | 请求入参 / DTO | 响应 VO | 核心说明 |
| --- | --- | --- | --- | --- | --- | --- |
| 53 | `POST /open/v1/files` | `OpenFileController` | 组织成员（幂等） | `OpenFileCreateDTO` | `OpenFileCreateVO` | 申请单次预签名上传地址，返回 `fileId`、`uploadUrl`、`expireAt` |
| 54 | `POST /open/v1/files/multipart/init` | `OpenFileController` | 组织成员（幂等） | `OpenFileCreateDTO` | `OpenMultipartUploadInitVO` | 初始化分块会话；COS 返回 `mode=MULTIPART` 及 `uploadId`/`partSize`/`partCount`，本地存储自动回退 `mode=SINGLE` |
| 55 | `POST /open/v1/files/multipart/part-urls` | `OpenFileController` | **文件创建人本人**（幂等） | `OpenMultipartPartUrlsDTO` | `OpenMultipartPartUrlsVO` | 批量签发分块预签名 `PUT` 地址 |
| 56 | `POST /open/v1/files/multipart/complete` | `OpenFileController` | **文件创建人本人**（幂等） | `OpenMultipartCompleteDTO` | `void` | 提交分块 `partNumber` + `etag` 合并并执行 `probe` 大小核验，推进资源至 `Uploaded` |
| 57 | `POST /open/v1/files/multipart/abort` | `OpenFileController` | **文件创建人本人**（幂等） | `OpenMultipartAbortDTO` | `void` | 中止未完成的分块上传并释放远端碎片 |

### 6. 域 F：个人工坊、阻塞巡检与站内通知（6 个）

| # | 方法与路径 | Controller | 权限边界 | 请求入参 / DTO | 响应 VO | 核心说明 |
| --- | --- | --- | --- | --- | --- | --- |
| 58 | `GET /open/v1/workshop/projects` | `OpenWorkshopController` | 组织成员 | `OpenWorkshopProjectListDTO` | `OpenPageVO<OpenProjectVO>` | 游标查询个人工坊企划；支持 `keyword`、`typeId`、`onlyLeader`、`updatedSince`，含结构化 `tags`、`customFields` 与 `canManage` |
| 59 | `GET /open/v1/workshop/blockers` | `OpenWorkshopController` | 组织成员（`scope=ORG` 需企划代管） | `OpenWorkshopBlockerListDTO` | `OpenWorkshopBlockerPageVO` | 分页巡检阻塞项目、卡点槽位与统计摘要；支持 `scope`（默认 `MINE`，具备企划代管权限可切 `ORG`）、`blockerType`、`minStaleDays`、`onlyRejected`、`typeId`、`assigneeId`、`keyword`、`sortBy`，返回 `canViewOrg` 与 `mine` |
| 60 | `GET /open/v1/notifications/status` | `OpenNotificationController` | 组织成员 | 无 | `OpenNotificationStatusVO` | 轻量探测当前组织下是否存在未读站内通知（`hasUnread`） |
| 61 | `GET /open/v1/notifications` | `OpenNotificationController` | 组织成员 | `OpenNotificationListDTO` | `OpenNotificationPageVO` | `(created_at, id)` 游标查询站内通知列表（支持 `unreadOnly`），附带总未读数 `unreadCount` |
| 62 | `PUT /open/v1/notifications/{id}/read` | `OpenNotificationController` | **通知接收人本人**（幂等） | 路径 `id` | `OpenNotificationReadVO` | 标记单条通知已读，返回 `{id, readAt}` |
| 63 | `PUT /open/v1/notifications/read-all` | `OpenNotificationController` | 组织成员（幂等） | 无 | `OpenNotificationReadAllVO` | 将当前组织下全部未读通知标记已读，返回 `{readAt}` |

---

## 六、外部生态协作边界与扩展开发清单

### 1. 与出站 Webhook 及 MCP 的职责分工

- **出站 Webhook（详见 [`docs/event-bus-webhook.md`](event-bus-webhook.md)）**：负责低延迟主动推送领域变更事件（带 `X-Longlian-Signature` HMAC-SHA256 签名）。Webhook 载荷仅携带自描述核心摘要，不内嵌大表单或短期文件下载链接；外部接收方验签后使用 `X-Api-Key` 回查 `/open/v1/**` 拉取详情、签发读取链接或调用写接口推进下一工序。
- **MCP 服务（详见 [`docs/mcp.md`](mcp.md)）**：面向大语言模型 Agent 的交互协议层；REST 形态的确定性自动化集成统一走 `/open/v1/**`。

### 2. 新增或演进开放接口必检清单

后续在 `controller/open/` 新增或扩展接口时，必须逐项满足以下工程门禁：

1. **命名规范**：所有 `@Tag`、`@Operation`、`@Schema` 描述及错误提示对外统一使用「**白箱**」，严禁出现「龙联 OA」字样（`OpenApiExportApiTest` 会全文扫描导出规范做强断言）。
2. **契约隔离与兼容**：新增入参/出参统一放在 `pojo/dto/open/` 与 `pojo/vo/open/`；已有 `Open*VO` 字段只增不删、不改类型，新增 ID 字段一律标注 `@JsonLongIdString` + `@Schema(type = "string")`。
3. **写操作幂等接线**：所有写接口（`POST`、`PUT`、`PATCH`、`DELETE`）必须通过 `OpenIdempotencySupport.buildParams(request, principal)` + `openWriteCommandService.execute(...)` 包裹，并在 Swagger 上通过 `@Parameter` 声明必传请求头 `X-Idempotency-Key`。
4. **权限与模板收口**：调用涉及企划/项目/任务管理的底层方法时，统一传入 `allowAdminOverride = true`（走 `PlanningAccessPolicy` 校验负责人或 `org:planning-override`）；不得暴露组织管理后台（`/orgadmin/**`）能力；流程模板仅允许使用当前组织的组织通用模板。
5. **双层测试覆盖**：同时补齐 `controller/open/` 单元测试（校验参数裁剪、`allowAdminOverride = true` 传递、边界分支）与 `app/src/test/java/online/longlian/app/api/open/` 下的端到端 API 集成测试（覆盖组织隔离、企划代管权限矩阵与实时回收、幂等重放与冲突、OpenAPI Schema 导出兼容性）。
