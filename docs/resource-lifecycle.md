# 资源生命周期与统一回收设计说明

本文档说明白箱后端文件资源（`resource` 表）的统一生命周期管理设计、后台回收定时任务的当前实现与配置约定，以及面向数据规模增长的演进方向与接入约束。

> 文件上传与分块上传流程另见 [`docs/multipart-upload.md`](multipart-upload.md)，读取链接与 CDN 鉴权另见 [`docs/cdn.md`](cdn.md)。

---

## 一、设计初衷与定位

文件资源的回收采用 **「业务只管绑定新资源 + 后台统一垃圾回收（GC） + 保留期兜底」** 模式，而非在每个业务的删除、替换分支中由业务代码显式弃置旧资源：

- **降低业务开发心智负担**：业务更新封面、头像、企划附件或任务提交时，只需调用 `ResourceService.bindBizResource(s)` 绑定新文件，无需在各个修改/删除分支中手动追踪旧资源是否仍被引用。
- **防漏释放与防误删**：避免业务分支遗漏导致对象存储永久泄漏，也避免共享或并发替换场景下误删仍在使用的文件；进入弃置后仍保留一定周期（默认 30 天）再物理删除，为排障与恢复留出安全窗口。
- **职责收口**：资源状态推进、引用判定、存储物理删除与体积核对统一收敛在 `infra/storage` 与 `scheduled/task`。

> 例外：组织文件页用户主动点击「删除任务提交文件」要求列表立即可见并立即停止签发读取链接，因此保留同步入口 `ResourceDeprecationService#deprecateTaskSubmitFile`（仍校验封面、头像、企划附件、站点图标是否复用该资源，避免误伤其他资料）。

---

## 二、资源状态机与核心字段

核心表为 `resource`（定义见 `db/schema.sql`），状态流转由 `process_status`、`biz_id`、`deprecated_at`、`storage_cleaned_at` 共同表达：

| 字段 | 含义 |
| --- | --- |
| `process_status` | `0-Pending`（待上传）、`3-Uploaded`（已上传待绑定）、`1-Activated`（已绑定激活）、`2-Deprecated`（已弃置） |
| `biz_type` / `biz_id` | 业务类型与归属业务对象 ID；未绑定前 `biz_id = 0`，绑定激活后写入对应业务对象 ID |
| `deprecated_at` | 已绑定资源进入保留期的弃置时间；从未绑定过的文件回收时不写该字段 |
| `storage_cleaned_at` | 底层存储（COS / 本地目录）物理删除完成时间，非空表示已完成物理回收 |
| `cleanup_attempts` / `cleanup_next_at` / `cleanup_error` | 物理删除重试计数、下次重试时间与最近一次错误摘要（含对账发现的 `"对象不存在"`） |
| `size_checked_at` | 最近一次与存储后端核对对象实际字节数的时间 |

### 生命周期流转图

```mermaid
flowchart TD
    P["Pending (待上传, biz_id=0)"] -->|"上传完成 / 分块合并"| U["Uploaded (已上传待绑定, biz_id=0)"]
    P -->|"业务直接绑定并 probe 校验"| A["Activated (已激活, biz_id>0)"]
    U -->|"业务表单绑定"| A
    P -->|"取消分块上传 abort"| D0["Deprecated + storage_cleaned_at"]
    P -->|"超未绑定保留期 (24h)"| CU["resource-cleanup: cleanupUnbound"]
    U -->|"超未绑定保留期 (24h)"| CU
    CU -->|"CAS 置 Deprecated 并物理删除"| C["Cleaned (storage_cleaned_at != NULL)"]
    A -->|"文件页主动删除 (同步) / resource-deprecation (定时)"| D["Deprecated (保留期, deprecated_at != NULL)"]
    D -->|"满废弃保留期 (30d) 后 resource-cleanup: cleanupAbandoned"| C
```

### 绑定不变量（Binding Contract）

`ResourceService#validateBind` 强制要求：

1. 待绑定资源必须属于当前上传人（及对应组织）、`biz_type` 与调用方声明一致；
2. 仅允许绑定 **`biz_id == 0L`** 且处于 `Pending` 或 `Uploaded` 的资源；
3. 已激活资源**不允许二次绑定**到其他业务对象（表单原样保存同一 `fileId` 时由调用方跳过绑定）。

由此确立了一条核心不变量：**每条 `Activated` 资源严格 1:1 归属于其 `(biz_type, biz_id)` 对应的业务对象**。

当前已注册的 `biz_type` 与引用位置如下：

| `biz_type` | `biz_id` 对应对象 | 引用表与字段 |
| --- | --- | --- |
| `cover` | `project.id` | `project.cover_file_id` |
| `thumbnail` | `project.id` | `project.thumbnail_file_id` |
| `avatar` | `user.id` 或 `organization.id` | `user.avatar_file_id`、`organization.avatar_file_id` |
| `project_attachment` | `project.id` | `project_attachment.file_id`（按 `project_id` 关联） |
| `site_icon` | `organization_site.id` | `organization_site.icon_file_id` |
| `task_submit` | `task_instance.id` | `task_submission.metadata`、`task_instance.draft_metadata`（JSON 中的 `"fileId"`） |

---

## 三、两个核心定时任务的当前实现

两个任务均通过 `ScheduledTaskEngine` 注册（使用 `LockService` 分布式锁防多实例并发，且调度引擎仅在执行失败时打印 `ERROR` 日志，不输出常规开始/成功 `INFO` 日志）。

### 1. `resource-deprecation`（未引用资源标为弃置）

- **任务类**：`ResourceDeprecationTask`
- **默认 Cron**：`0 15 * * * ?`（每小时第 15 分钟）
- **核心类**：`ResourceDeprecationService#deprecateUnreferenced`、`ResourceMapper#deprecateIfUnreferenced`

**执行逻辑**：

1. 以主键游标 `id > lastId LIMIT 100` 循环分页扫描所有 `process_status = Activated`、`storage_cleaned_at IS NULL`、`deleted_at IS NULL` 的资源。
2. 对每条资源执行单条原子 `UPDATE resource SET process_status = Deprecated, deprecated_at = executeTime`：
   - 在同一条 SQL 中通过 **7 个 `NOT EXISTS` 子查询**校验 `project`、`user`、`organization`、`project_attachment`、`organization_site`、`task_submission`、`task_instance` 均无有效引用，避免扫描期间刚新保存的引用被误标弃置。
3. 本批存在被标弃置的资源时，批量调用 `resourceReadMetadataCache.evictAll(...)` 清理读取元数据缓存。

### 2. `resource-cleanup`（过期文件回收与体积对账）

- **任务类**：`UnboundResourceCleanupTask`
- **默认 Cron**：`0 0 * * * ?`（每小时整点）
- **核心类**：`UnboundResourceCleanupService#cleanup`

每次触发按顺序执行三步，每步固定取前 `LIMIT 100` 条（单轮不循环，避免单次持锁过长）：

1. **`cleanupUnbound`（回收未绑定文件）**
   - 筛选 `biz_id = 0`、`process_status IN (Pending, Uploaded, Deprecated)`、`created_at <= executeTime - max(unboundResourceRetention, presignedUrlTtlSeconds)`、`storage_cleaned_at IS NULL` 且到达重试时间的记录。
   - 先用条件 `UPDATE` 将状态 CAS 更新为 `Deprecated`（与业务绑定竞争；绑定先成功则放弃删除），抢占成功后调用 `StorageService#delete` 物理删除对象并写入 `storage_cleaned_at`。
2. **`cleanupAbandoned`（回收已弃置期满文件）**
   - 筛选 `biz_id != 0`、`process_status = Deprecated`、`deprecated_at <= executeTime - abandonedResourceRetention`、`storage_cleaned_at IS NULL` 且到达重试时间的记录。
   - 逐条调用 `StorageService#delete` 物理删除并写入 `storage_cleaned_at`。
   - 以上两步若存储删除抛异常，递增 `cleanup_attempts` 并按阶梯退避设置 `cleanup_next_at`：`5m → 15m → 1h → 6h → 24h`（之后保持 24h）。
3. **`reconcileSizes`（核对对象实际大小与缺失巡检）**
   - 筛选 `storage_cleaned_at IS NULL`、`created_at <= executeTime - sizeReconcileInterval` 且 `size_checked_at IS NULL OR size_checked_at <= executeTime - sizeReconcileInterval` 的记录（按 `size_checked_at ASC, id ASC` 排序）。
   - 逐条调用 `StorageService#findContentLength`（COS 对应 `HEAD` 请求）：存在则刷新 `size_checked_at` 并修正偏差的 `file_size`；已绑定资源对象缺失则在 `cleanup_error` 记录 `"对象不存在"`；调用异常时打 `WARN` 并推进 `size_checked_at` 防止阻塞队列。

### 3. 相关配置项

定义见 `StorageProperties`（配置前缀 `storage`）：

| 配置项 | 默认值 | 含义 |
| --- | --- | --- |
| `storage.presigned-url-ttl-seconds` | `300` | 单次上传预签名有效期（秒）；未绑定清理截止时间至少不短于此值 |
| `storage.unbound-resource-retention` | `24h` | 未绑定上传的保留期，期满由 `cleanupUnbound` 物理删除 |
| `storage.abandoned-resource-retention` | `30d` | 弃置资源的保留期（自 `deprecated_at` 起算），期满由 `cleanupAbandoned` 物理删除 |
| `storage.size-reconcile-interval` | `7d` | 存储大小核对间隔；同时作为新文件首次纳入对账的创建后等待时长，天然避开单传（5 分钟）与分块会话（2 小时）在途窗口 |

---

## 四、当前实现的已知局限与演进方向

当前实现在中小数据量下稳定可靠，但随着资源数与任务提交记录持续增长，存在以下明确的可演进点：

### 1. `resource-deprecation` 的扫描复杂度（$O(N \times M)$）

- **现状局限**：`ResourceMapper#deprecateIfUnreferenced` 目前未利用 `resource` 表上已有的 `biz_type` 与 `biz_id`，对每条 `Activated` 资源都会向 7 张表做 `NOT EXISTS`。对照 `db/schema.sql`，其中仅 `organization_site.icon_file_id` 有索引，其余 6 张表均无可用索引，尤其是 `task_submission.metadata` 与 `task_instance.draft_metadata` 使用前导 `%LIKE%` 必走全表扫描。
- **不采用的方案**：不建议将全库被引用的 `file_id` 一次性收集到 JVM 内存 `Set<Long>` 后做差集（生产堆空间受限时存在随业务膨胀的无界内存增长风险）。
- **推荐演进方案（$O(1)$ 内存 + 主键/唯一索引精准反查）**：
  - 保持现有的 `LIMIT 100` 游标分批扫描（JVM 内存恒定 $O(1)$）；
  - 依托 `validateBind` 的 1:1 归属不变量，按 `(biz_type, biz_id)` 精准路由反查条件，全部命中现有主键或唯一索引，无需新增表或额外索引：
    - `cover` / `thumbnail` → `project(id = #{bizId})` 主键点查，校验 `cover_file_id` / `thumbnail_file_id`
    - `avatar` → `user(id = #{bizId})` 与 `organization(id = #{bizId})` 双主键点查，校验 `avatar_file_id`
    - `project_attachment` → `project_attachment(project_id = #{bizId}, file_id = #{id})` 命中唯一索引 `uk_project_attachment_file`
    - `site_icon` → `organization_site(id = #{bizId})` 主键点查，校验 `icon_file_id`
    - `task_submit` → `task_instance(id = #{bizId})` 主键点查 `draft_metadata` + `task_submission(task_instance_id = #{bizId})` 命中 `uk_task_submission_version` 仅扫描该任务的提交版本
  - **场景覆盖**：业务对象被软删除（`deleted_at IS NOT NULL`）或业务对象换绑了新资源（如企划更换封面后 `project.cover_file_id != 旧资源 id`），旧资源的 `biz_id` 仍指向原对象，主键点查均可准确判定为无引用并标记弃置。
  - **安全兜底**：
    - 遇到未识别的 `biz_type` 或历史脏数据（`biz_id <= 0`）默认跳过不弃置并打印 `WARN`；
    - 改造落地前需先确认存量 `Activated` 数据的 `biz_id > 0` 完整性，且业务侧需持续遵守「不跨业务对象直接拷贝复用同一 `resource_id`」约束（若未来需要跨对象共享，再引入带索引的引用关联表）。

### 2. `resource-cleanup` 的对账语义耦合与重试治理

- **`size-reconcile-interval` 双重语义**：当前同时控制「新文件首次对账延迟」与「存量历史文件复核周期」。对象存储文件上传后内容不可变，长期看更合理的演进是将二者拆分为独立参数（例如首次延迟 `24h`、存量复核 `30d` 或仅对 `size_checked_at IS NULL` 核对一次）。
- **单轮容量与耗时**：每步 `LIMIT 100` 串行发起远程 `DELETE`/`HEAD` 并逐条写库；每小时调度可支持最高 2,400 条/天，若未来单日批量回收规模超过该值，可再考虑适度放宽单轮批次数或并发删除。
- **失败重试封顶**：当前失败退避到 `24h` 后会持续每天重试，后续可视需要增加最大重试次数告警或死信标记。

### 3. 调度日志表（`scheduled_task_log`）治理

- `ScheduledTaskEngine` 每次触发都会向 `scheduled_task_log` 写入一条执行记录（含每 15 秒执行一次的 `outbox-dispatch`，日增约 5,760 行），目前尚无自动清理机制；后续建议增加按保留期清理该表的定时任务，或允许高频轮询任务在空跑时跳过落表。

---

## 五、新增文件业务类型时的接入检查清单

由于资源弃置采用统一 GC 机制，今后每当新增一种引用 `resource.id` 的业务类型或字段，**必须**同步完成以下检查，否则新业务上传的正常文件会在下一轮 `resource-deprecation` 被误标弃置并在 30 天后物理删除：

1. 在 `PatternConstants.FILE_BIZ_TYPE_PATTERN` 与对应上传入口白名单中登记新 `biz_type`。
2. 业务保存时通过 `ResourceService.bindBizResource(s)` 绑定新文件，确保写入正确的 `biz_type` 与归属 `biz_id`，不跨业务对象直接拷贝 `resource_id`。
3. 同步更新 `ResourceMapper#deprecateIfUnreferenced`（及若需防误删，同步检查 `ResourceMapper#deprecateTaskSubmitFile`），纳入新业务表的引用校验。
4. 补齐 `ResourceDeprecationServiceTest` / `ResourceDeprecationTaskApiTest` 中对应新业务类型的「仍在引用时不弃置」与「解绑/删除后标为弃置」用例。
