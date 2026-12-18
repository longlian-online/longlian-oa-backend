# 资源生命周期与统一回收设计方案

本文档定义白箱后端文件资源（`resource` 表）的目标生命周期管理与统一回收（GC）落地方案，作为后续改造实现与新增文件业务类型接入的设计依据。

> 文件上传与分块上传流程见 [`docs/multipart-upload.md`](multipart-upload.md)，读取链接与 CDN 鉴权见 [`docs/cdn.md`](cdn.md)。

---

## 一、设计目标与定位

文件资源回收采用 **「业务只管绑定新资源 + 后台统一垃圾回收（GC） + 保留期兜底」** 模式：

- **业务零心智负担**：业务更新封面、头像、企划附件或任务提交时，只需调用 `ResourceService.bindBizResource(s)` 绑定新文件，无需在各个修改或删除分支中手动维护旧资源的弃置状态。
- **防漏释放与防误删**：避免业务分支遗漏造成对象存储永久泄漏；已绑定资源标为弃置后保留 `30d` 再物理删除，留出排障与恢复窗口。
- **可控开销与线性扩展**：扫描过程保持恒定 $O(1)$ JVM 内存（不将全库引用集加载进内存），引用反查全部命中主键或唯一索引（$O(\log M)$），避免随业务数据膨胀拖垮数据库。
- **职责收口**：资源状态推进、引用判定、存储物理删除与体积核对统一收敛在 `infra/storage` 与 `scheduled/task`。

> 例外：组织文件页用户主动点击「删除任务提交文件」要求列表立即可见并立即停止签发读取链接，继续走同步入口 `ResourceDeprecationService#deprecateTaskSubmitFile`（同步校验封面、头像、企划附件与站点图标是否复用该资源）。

---

## 二、资源状态机与绑定不变量

核心表为 `resource`（定义见 `db/schema.sql`），通过以下字段表达资源完整生命周期：

| 字段 | 含义 |
| --- | --- |
| `process_status` | `0-Pending`（待上传）、`3-Uploaded`（已上传待绑定）、`1-Activated`（已绑定激活）、`2-Deprecated`（已弃置） |
| `biz_type` / `biz_id` | 业务类型与归属业务对象 ID；未绑定前 `biz_id = 0`，绑定激活后写入对应业务对象 ID |
| `deprecated_at` | 已绑定资源进入保留期的弃置时间；从未绑定文件的回收不写该字段 |
| `storage_cleaned_at` | 底层存储（COS / 本地目录）物理删除完成时间，非空表示物理回收完成 |
| `cleanup_attempts` / `cleanup_next_at` / `cleanup_error` | 物理删除重试计数、下次重试时间与最近一次错误摘要（含对账标记的 `"对象不存在"`） |
| `size_checked_at` | 最近一次与存储后端核对对象实际字节数的时间 |

### 生命周期流转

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

### 核心绑定不变量（1:1 归属约束）

`ResourceService#validateBind` 持续强制以下不变量：

1. 待绑定资源必须属于当前上传人（及对应组织），且 `biz_type` 与调用方声明一致；
2. 仅允许绑定 `biz_id == 0L` 且状态为 `Pending` 或 `Uploaded` 的资源；
3. 已激活资源不可二次绑定，业务代码**禁止跨业务对象直接拷贝复用同一 `resource_id`**（表单原样保存同一 `fileId` 时由调用方跳过绑定）。

在此约束下，每条 `Activated` 资源均严格 1:1 归属于其 `(biz_type, biz_id)` 对应的业务对象。

---

## 三、未引用资源弃置方案（`resource-deprecation`）

- **调度入口**：`ResourceDeprecationTask`（通过 `ScheduledTaskEngine` 调度并加分布式锁）
- **目标调度频率**：每小时错峰执行（`0 15 * * * ?`）或每日凌晨低峰执行（`0 0 3 * * ?`）

### 1. 游标分批与 $O(1)$ 内存扫描

按主键游标 `id > lastId LIMIT 100` 分批扫描 `process_status = Activated`、`storage_cleaned_at IS NULL`、`deleted_at IS NULL` 的资源；每批仅在内存中持有至多 100 条记录的元数据（`id`、`biz_type`、`biz_id`、`org_id`），不将全库引用集合装入 JVM 堆。

### 2. 按 `(biz_type, biz_id)` 主键 / 唯一索引精准反查

弃置判定不再对全库 7 张业务表做无条件扫描，而是按每条资源的 `(biz_type, biz_id)` 精准路由到对应表，确保全部命中主键或唯一索引，并在单条原子 `UPDATE ... WHERE NOT EXISTS (...)` 中完成判定与状态更新：

| `resource.biz_type` | 反查条件（全部满足则视为仍在引用，否则标为 `Deprecated`） | 命中索引 |
| --- | --- | --- |
| `cover` / `thumbnail` | `project WHERE id = #{bizId} AND deleted_at IS NULL AND (cover_file_id = #{id} OR thumbnail_file_id = #{id})` | `project` 主键 `PRIMARY(id)` |
| `avatar` | `user WHERE id = #{bizId} AND deleted_at IS NULL AND avatar_file_id = #{id}` 或 `organization WHERE id = #{bizId} AND deleted_at IS NULL AND avatar_file_id = #{id}` | `user` / `organization` 主键 `PRIMARY(id)` |
| `project_attachment` | `project_attachment WHERE project_id = #{bizId} AND file_id = #{id} AND deleted_at IS NULL` | 唯一索引 `uk_project_attachment_file(project_id, file_id)` |
| `site_icon` | `organization_site WHERE id = #{bizId} AND deleted_at IS NULL AND icon_file_id = #{id}` | `organization_site` 主键 `PRIMARY(id)` |
| `task_submit` | `task_instance WHERE id = #{bizId} AND deleted_at IS NULL AND draft_metadata LIKE CONCAT('%"fileId":"', #{id}, '"%')` 或 `task_submission WHERE task_instance_id = #{bizId} AND deleted_at IS NULL AND metadata LIKE CONCAT('%"fileId":"', #{id}, '"%')`（并校验关联 `task_instance.deleted_at IS NULL`） | `task_instance` 主键 `PRIMARY(id)` + `uk_task_submission_version(task_instance_id, version_no)` |

该路由同时完整覆盖两类失效场景：
- **业务对象删除**：对应行 `deleted_at IS NOT NULL`，反查为空 → 准确标为 `Deprecated`。
- **业务对象换绑或清空资源**（如企划更换封面、用户更换头像、任务暂存替换附件）：旧资源的 `biz_id` 仍指向原业务对象，按主键查出该对象后其当前文件引用已不等于旧资源 ID → 准确标为 `Deprecated`，新资源则保持 `Activated`。

### 3. 缓存一致性与安全兜底

- **缓存驱逐**：本批存在被标为 `Deprecated` 的资源时，批量调用 `resourceReadMetadataCache.evictAll(...)` 清理读取元数据缓存。
- **未知类型与异常数据防误删**：遇到未登记的 `biz_type` 或 `biz_id <= 0` 的异常 `Activated` 记录时，默认跳过不弃置并打印 `WARN` 日志（宁可暂不回收，绝不误删）。
- **上线前置核验**：切换至按 `(biz_type, biz_id)` 精准反查前，需一次性核查生产存量 `Activated` 资源是否全部满足 `biz_id > 0` 且 `biz_type` 合法。
- **防漏表守门**：通过架构测试或单元测试强制校验所有已声明的 `biz_type` 均已纳入弃置路由，防止新增文件业务类型时遗漏。

---

## 四、物理清理与存储体积对账方案（`resource-cleanup`）

- **调度入口**：`UnboundResourceCleanupTask`（通过 `ScheduledTaskEngine` 调度并加分布式锁）
- **目标调度频率**：每小时整点执行（`0 0 * * * ?`），每步固定 `LIMIT 100`（单日最高可消化 2,400 条，兼顾低频与防积压）

### 1. 三段执行职责

1. **`cleanupUnbound`（回收未绑定文件）**
   - 筛选 `biz_id = 0`、`process_status IN (Pending, Uploaded, Deprecated)`、`created_at <= executeTime - max(unboundResourceRetention, presignedUrlTtlSeconds)`、`storage_cleaned_at IS NULL` 且到达重试时间的记录。
   - 先执行条件 `UPDATE` 将 `process_status` CAS 推进至 `Deprecated`（与业务绑定并发竞争；绑定先成功则放弃删除），抢占成功后调用 `StorageService#delete` 物理删除并写入 `storage_cleaned_at`。
2. **`cleanupAbandoned`（回收保留期满的弃置文件）**
   - 筛选 `biz_id != 0`、`process_status = Deprecated`、`deprecated_at <= executeTime - abandonedResourceRetention`、`storage_cleaned_at IS NULL` 且到达重试时间的记录。
   - 调用 `StorageService#delete` 物理删除并写入 `storage_cleaned_at`。
3. **`reconcileSizes`（体积核对与缺失巡检）**
   - 将「新文件首次核对延迟」与「存量文件复核周期」解耦：
     - **首次核对延迟**（建议 `24h`）：仅针对 `created_at <= executeTime - firstCheckDelay` 且 `size_checked_at IS NULL` 的新文件，天然避开单次预签名（5 分钟）与分块上传会话（2 小时）在途窗口，及时发现缺失或修正实际体积；
     - **存量复核周期**（建议 `7d`～`30d`）：对已核对过的存量文件按较长周期低频巡检，避免对象存储不可变文件产生高频无效 `HEAD` 请求。
   - 调用 `StorageService#findContentLength`：存在则更新 `size_checked_at` 并在偏差时修正 `file_size`；已绑定资源对象缺失则在 `cleanup_error` 标记 `"对象不存在"`；调用异常时打 `WARN` 并推进 `size_checked_at` 防止阻塞后续队列。

### 2. 失败退避与配置约定

- 物理删除异常时递增 `cleanup_attempts`、记录截断后的 `cleanup_error`，并按阶梯退避设置 `cleanup_next_at`：`5m → 15m → 1h → 6h → 24h`；超过预期重试次数后通过日志或监控告警暴露，避免脏数据无限静默重试。

| 配置项 | 期望默认值 | 说明 |
| --- | --- | --- |
| `storage.presigned-url-ttl-seconds` | `300` | 单次上传预签名有效期（秒），未绑定回收截止时间不短于该值 |
| `storage.unbound-resource-retention` | `24h` | 未绑定上传的保留期，期满执行物理删除 |
| `storage.abandoned-resource-retention` | `30d` | 已绑定弃置资源的保留期（自 `deprecated_at` 起算），期满执行物理删除 |
| `storage.size-reconcile-first-delay` | `24h` | 新文件首次纳入体积核对的等待时长（避开在途上传窗口） |
| `storage.size-reconcile-interval` | `7d`～`30d` | 存量已核对文件的复核周期（降低 COS `HEAD` 频次） |

---

## 五、调度可观测性与日志治理约定

- **精简常规执行日志**：`ScheduledTaskEngine` 仅在任务执行失败时打印 `ERROR` 日志，抢锁跳过与停机拒绝打印 `WARN` 日志，不打印常规「开始执行 / 执行成功」`INFO` 日志。
- **消除空跑噪音**：`ResourceDeprecationService` 本轮无弃置资源时不打印空跑 `INFO` 日志，仅在实际弃置了资源或遇到异常 `biz_type` 时输出日志。
- **执行日志表治理**：`scheduled_task_log` 需配套按保留期定期清理策略；对于高频轮询类任务（如每 15 秒执行的 `outbox-dispatch`），空跑轮次应跳过落表，防止日志表持续膨胀。

---

## 六、新增文件业务类型的接入检查清单

今后新增任何引用 `resource.id` 的业务类型或字段时，必须同步完成以下四项：

1. 在 `PatternConstants.FILE_BIZ_TYPE_PATTERN` 与对应上传入口白名单中登记新 `biz_type`。
2. 业务保存时统一通过 `ResourceService.bindBizResource(s)` 绑定新资源，确保写入准确的 `(biz_type, biz_id)`，不跨业务对象直接拷贝 `resource_id`。
3. 在 `resource-deprecation` 的按 `(biz_type, biz_id)` 反查路由中补齐新类型的引用校验（若需防止文件页误删，同步校验 `deprecateTaskSubmitFile`）。
4. 补齐对应 `biz_type` 的单元测试与 API 测试，覆盖「仍在引用时不弃置」「换绑后旧资源标为弃置」「业务对象删除后标为弃置」三类场景。
