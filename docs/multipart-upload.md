# 文件分块上传技术设计

本文件说明后端大文件分块上传的模式边界、总体架构、交互时序、核心类设计、资源状态流转与清理机制、前端消费契约以及 COS 控制台配置与扩展指南。

---

## 一、背景与上传模式分类

系统对文件上传保持统一的「申请上传资源 → 直传对象存储 → 业务表单仅提交 `fileId`」契约，按文件大小与存储后端能力划分为**单次预签名直传**与 **COS 分块上传**两种模式：

| 维度 | 单次预签名直传（`SINGLE`） | COS 分块上传（`MULTIPART`） |
| --- | --- | --- |
| **触发条件** | 文件 `< 10 MiB`（含全部头像、封面、缩略图），或后端存储为 `LOCAL` | 文件 `≥ 10 MiB` 且后端存储为 `COS` |
| **入口接口** | `POST /common/file/upload`、`POST /open/v1/files`（或 `*/multipart/init` 回退 `SINGLE`） | `POST /common/file/multipart/{init,part-urls,complete,abort}`、`POST /open/v1/files/multipart/{init,part-urls,complete,abort}` |
| **传输协议** | 浏览器单次 `PUT` 预签名地址（默认 TTL `300s`） | 5 MiB 切块、3 并发 `PUT` 分块预签名地址（默认 TTL `2h`） |
| **对象头写入** | 预签名 PUT 必签头携带 `Content-Disposition` | `InitiateMultipartUpload` 的 `ObjectMetadata` 写入 `Content-Disposition` |
| **容错与续传** | 失败重传整文件 | 单块自动重试 3 次（含 403 换签）；仍失败则页面内保留已传分块，支持原地点击重试补传剩余分块 |
| **数据库表变更** | 无 | 无（复用 `resource` 表与 Redis 临时会话） |

> 大小上限与业务类型约束在两种模式下完全一致：封面/缩略图 10 MiB，普通文件及音视频 50 MiB，压缩包（`zip/rar/7z`）500 MiB。站内 `/common/file/multipart/*` 与开放接口 `/open/v1/files/multipart/*`（详见 [`docs/openapi.md`](openapi.md)）共用同一套 `MultipartUploadService` 编排与 Redis 会话。

---

## 二、总体架构与交互时序

分块上传编排完全收敛在 `infra/storage` 基础设施层，向上对业务表单透明：合并完成后将 `resource.process_status` 推进至 `Uploaded`，业务提交继续走既有的 `ResourceService.bindBizResource(s)`（`Uploaded → Activated`）。

```text
前端 useUploadFile / multipartUpload.ts
   ├─ < 10 MiB ──► POST /common/file/upload ──► ResourceService.create() ──► 单次 PUT
   │
   └─ ≥ 10 MiB ──► POST /common/file/multipart/init ──► MultipartUploadService.init()
                      ├─ 非 COS (LOCAL) ──► 返回 mode=SINGLE + uploadUrl ──► 单次 PUT
                      └─ COS ──► CosStorageService.initiateMultipartUpload()
                                   ├─ 落库 resource (Pending) + 写 Redis (file:multipart:{fileId}, TTL 2h)
                                   ├─ POST /common/file/multipart/part-urls (单批最多 20 块, URL TTL 2h)
                                   ├─ 浏览器 3 并发 XHR PUT COS 分块 → 收集 ETag (支持中断保留 + 原地续传)
                                   ├─ 完成: POST /common/file/multipart/complete → 合并 + probe 校验 → resource=Uploaded
                                   └─ 取消: POST /common/file/multipart/abort → 释放 COS 分片 → resource=Deprecated
```

### 整体交互时序图

```mermaid
sequenceDiagram
    autonumber
    actor User as 用户 / 前端 (useUploadFile)
    participant Ctrl as "FileStorageController"
    participant MP as "MultipartUploadService"
    participant Redis as "Redis (file:multipart:{fileId})"
    participant DB as "MariaDB (resource)"
    participant COS as "腾讯云 COS"
    participant Biz as "业务接口 (任务提交 / 企划附件)"

    rect rgb(240, 249, 255)
        Note over User,COS: 1. 初始化分块会话
        User->>Ctrl: POST /common/file/multipart/init (CreateFileReqDTO)
        Ctrl->>MP: init(params)
        MP->>COS: initiateMultipartUpload(key, Content-Disposition)
        COS-->>MP: uploadId
        MP->>DB: INSERT resource (process_status = Pending, biz_id = 0)
        MP->>Redis: SET file:multipart:{fileId} (TTL = 2h)
        MP-->>User: mode=MULTIPART, fileId, uploadId, partSize, partCount
    end

    rect rgb(245, 247, 250)
        Note over User,COS: 2. 按批签发与并发上传（含自动重试 / 页面内续传）
        User->>Ctrl: POST /common/file/multipart/part-urls (partNumbers[1..20])
        Ctrl->>MP: signPartUrls(params)
        MP->>Redis: 校验会话存在、uploadId 与 creatorId/orgId 归属
        MP->>DB: 校验 resource 为 Pending 且 biz_id = 0
        MP->>COS: generatePresignedPartUploadUrl (TTL = 2h)
        MP-->>User: urls[{ partNumber, uploadUrl }]
        loop 3 并发 XHR PUT（单块失败退避重试最多 3 次）
            User->>COS: PUT uploadUrl (slice chunk)
            COS-->>User: 200 OK + Expose-Headers: ETag
        end
        Note over User: 若单块 3 次仍失败则停在当前进度并保留已传 ETag；<br/>点击「重试」仅对未完成分块重新执行步骤 2
    end

    rect rgb(240, 253, 244)
        Note over User,Biz: 3. 合并校验与业务绑定
        User->>Ctrl: POST /common/file/multipart/complete (parts[{ partNumber, eTag }])
        Ctrl->>MP: complete(params)
        MP->>COS: completeMultipartUpload(key, uploadId, sortedParts)
        MP->>COS: probe(key, expectedFileSize)
        MP->>DB: UPDATE resource SET process_status = Uploaded WHERE Pending
        MP->>Redis: DEL file:multipart:{fileId}
        MP-->>User: 200 上传完成
        User->>Biz: 提交业务表单（仅传 fileId）
        Biz->>DB: ResourceService.bindBizResource (Uploaded → Activated)
    end

    rect rgb(254, 242, 242)
        Note over User,COS: 4. 取消上传（替代步骤 3）
        User->>Ctrl: POST /common/file/multipart/abort (fileId, uploadId)
        Ctrl->>MP: abort(params)
        MP->>COS: abortMultipartUpload(key, uploadId) (404 按幂等忽略)
        MP->>DB: UPDATE resource SET process_status = Deprecated, storage_cleaned_at = now
        MP->>Redis: DEL file:multipart:{fileId}
    end
```

---

## 三、核心类设计与包组织

所有分块上传能力均落在 `infra/storage/` 内，与 `ResourceService`、`CosStorageService` 和 `UnboundResourceCleanupService` 同包协作，严格遵守 `usecase → service → infra` 单向依赖与 Mapper 封装规范：

```mermaid
classDiagram
    class FileStorageController {
        +createFileUpload() ResourceCreateVO
        +initMultipartUpload() MultipartUploadInitVO
        +signMultipartPartUrls() MultipartPartUrlsVO
        +completeMultipartUpload() void
        +abortMultipartUpload() void
    }

    class MultipartUploadService {
        +init(ResourceCreateParamsBO) MultipartUploadInitResultBO
        +signPartUrls(MultipartPartUrlsParamsBO) List~MultipartPartUrlResultBO~
        +complete(MultipartCompleteParamsBO) void
        +abort(MultipartAbortParamsBO) void
    }

    class ResourceService {
        +create(ResourceCreateParamsBO) ResourceCreateResultBO
        ~buildPendingResource(ResourceCreateParamsBO) Resource
        ~contentDispositionFor(ResourceCreateParamsBO) String
        +bindBizResource(ResourceBindParamsBO) void
    }

    class StorageService {
        <<interface>>
        +supportsMultipart() boolean
        +initiateMultipartUpload(key, contentDisposition) String
        +generatePresignedPartUploadUrl(key, uploadId, partNumber, ttlSeconds) String
        +completeMultipartUpload(key, uploadId, parts) void
        +abortMultipartUpload(key, uploadId) void
    }

    class CosStorageService {
        +supportsMultipart() true
        +initiateMultipartUpload()
        +generatePresignedPartUploadUrl()
        +completeMultipartUpload()
        +abortMultipartUpload()
    }

    class LocalStorageService {
        +supportsMultipart() false
    }

    class ResourceMapper {
        +markUploadedIfPending() int
        +markAbortedIfPending() int
    }

    class UnboundResourceCleanupService {
        +cleanup(LocalDateTime) void
    }

    FileStorageController --> ResourceService
    FileStorageController --> MultipartUploadService
    MultipartUploadService --> ResourceService : 复用校验与 key 生成
    MultipartUploadService --> ResourceMapper : 条件更新状态
    MultipartUploadService --> StorageService : 按 storageType 路由
    StorageService <|.. CosStorageService
    StorageService <|.. LocalStorageService
    UnboundResourceCleanupService --> StorageService
```

### 架构与实现要点

1. **策略扩展点最小化**：`StorageService` 新增 5 个 `default` 方法（默认 `supportsMultipart() == false`，其余抛 `UnsupportedOperationException`），仅 `CosStorageService` 覆写实现，不污染 `LocalStorageService` 与 `NullStorageService`。
2. **初始化失败补偿**：`MultipartUploadService.init` 先调用 COS 获取 `uploadId`，再写库与写 Redis；若持久化任一步失败，立即补偿调用 `abortMultipartUpload` 避免遗留远端碎片。
3. **无 Wrapper 渗透**：`MultipartUploadService` 不直接构造 `LambdaUpdateWrapper`，所有状态条件更新收敛在 `ResourceMapper.markUploadedIfPending` 与 `ResourceMapper.markAbortedIfPending` 默认方法中。
4. **VO ID 序列化守护**：`MultipartUploadInitVO.fileId` 标注 `@JsonLongIdString`，通过 `ArchitectureRulesTest#voIdFieldsShouldSerializeAsString` 校验。

---

## 四、资源状态流转、Redis 会话与清理机制

```mermaid
stateDiagram-v2
    [*] --> Pending : init() 写库并建立 Redis 会话 (TTL 2h)
    Pending --> Uploaded : complete() 合并 + probe 校验通过
    Pending --> Deprecated : abort() 主动取消 (storage_cleaned_at = now)
    Pending --> Deprecated : 24h 未绑定由 UnboundResourceCleanupService 回收
    Uploaded --> Activated : 业务表单提交 bindBizResource()
    Uploaded --> Deprecated : 24h 未绑定由 UnboundResourceCleanupService 清理对象
```

### Redis 临时会话契约

- **Key**：`RedisConstants.MULTIPART_UPLOAD_SESSION + fileId`（即 `file:multipart:{fileId}`）
- **Payload**：`MultipartUploadSession(fileId, orgId, creatorId, storageKey, uploadId, partSize, partCount)`
- **TTL**：`storage.multipart.session-ttl`（默认 `2h`），覆盖慢速上传与页面内中断后手动续传窗口。
- **权限与防篡改校验**：`part-urls`、`complete`、`abort` 均校验当前登录用户的 `userId`、`orgId`、Redis 会话中的 `uploadId` 以及数据库中 `Resource` 的 `creatorId`、`orgId`、`bizId == 0L`、`processStatus == Pending`。

### 清理任务与碎片兜底

1. **`UnboundResourceCleanupService#reconcileSizes`**：存储体积对账查询直接过滤 `created_at <= executeTime - sizeReconcileInterval`（默认满 24 小时才纳入首次对账），在 SQL 层天然避开单次预签名（5 分钟）与分块上传会话（2 小时）的在途上传窗口，无需额外判断上传状态。
2. **未合并孤儿分片**：若用户直接关闭浏览器标签页未触发 `abort`，COS `deleteObject` 无法删除未合并分片，依赖 COS 存储桶生命周期规则（`AbortIncompleteMultipartUpload`）自动清理。

---

## 五、接口契约与配置项

### 接口清单（`/common/file/multipart`，均需 `@UserSession(OrganizationDeclaration.REQUIRED)`）

| 方法与路径 | 请求 DTO | 响应 VO | 核心校验 |
| --- | --- | --- | --- |
| `POST /common/file/multipart/init` | `CreateFileReqDTO` | `MultipartUploadInitVO` | 同 `/common/file/upload`；非 COS 存储自动返回 `mode=SINGLE` |
| `POST /common/file/multipart/part-urls` | `MultipartPartUrlsReqDTO` | `MultipartPartUrlsVO` | 分块编号去重后 `1..maxBatchParts` 且在 `1..partCount` 内 |
| `POST /common/file/multipart/complete` | `MultipartCompleteReqDTO` | `void` | `parts` 数量等于 `partCount`、覆盖 `1..partCount` 且无重复；合并后 `probe` 校验字节数 |
| `POST /common/file/multipart/abort` | `MultipartAbortReqDTO` | `void` | 仅资源创建人可取消；已 `Deprecated` 时幂等返回成功 |

### 应用配置（`StorageProperties.MultipartConfig`）

```yaml
storage:
  multipart:
    threshold-bytes: 10485760   # 10 MiB，前端触发分块阈值
    part-size-bytes: 5242880    # 5 MiB，单块大小（500 MiB = 100 块，远低于 COS 10000 块上限）
    session-ttl: 2h             # Redis 会话有效期
    part-url-ttl: 2h            # 单个分块 PUT 预签名 URL 有效期（不影响全局 300s 配置）
    max-batch-parts: 20         # 单次 /part-urls 最大签发块数
```

---

## 六、前端消费与容错契约

1. **上传引擎（`src/lib/multipartUpload.ts`）与 Hook（`src/hooks/useUploadFile.ts`）**：
   - 文件 `< 10 MiB` 或 `bizType === "avatar"` 仍走原有 `POST /common/file/upload` 单次直传；`≥ 10 MiB` 调用 `initMultipartUpload`，若后端返回 `mode === "SINGLE"` 自动回退单次直传。
   - 分块传输固定 `3` 并发、单批签发最多 `20` 块；每个分块通过 `XMLHttpRequest` 上传以获取字节级平滑进度并支持 `xhr.abort()`。
   - 单块失败指数退避重试最多 `3` 次（`1s → 2s → 4s`），遇 `403` 自动清除该块缓存并重新签发 URL。
   - 3 次仍失败时进入 `interrupted` 态，**不调用 `abort`**，在内存保留 `completedParts`；用户点击「重试」时跳过已完成分块仅补传剩余分块；仅点击「取消」或组件卸载时调用 `POST /common/file/multipart/abort`。
2. **业务组件接入**：
   - `FileUpload`（任务提交弹窗）：在原 `min-h-28` 虚线框内平滑切换为进度条与取消/重试操作，上传中或中断态通过 `onBusyChange` 锁定弹窗关闭、暂存与提交。
   - `ProjectAttachments`（企划详情附件区）：上传中/中断时在附件列表顶部插入等对齐临时行，提供进度条与重试/取消图标按钮，完成后无缝转为正式附件行。

---

## 七、COS 控制台前置配置与扩展指南

### COS 控制台必检配置

1. **CORS 规则**：`Allowed-Methods` 必须包含 `PUT`，`Expose-Headers` **必须包含 `ETag`**，否则浏览器跨源上传无法读取分块 `ETag` 导致合并失败。
2. **生命周期规则**：为目标 Bucket 配置「自动清理未完成的分片上传（AbortIncompleteMultipartUpload）」，建议过期时间 `1 天`。

### 后续扩展其他对象存储（如 S3 / OSS）

1. 在对应的 `StorageService` 实现类中覆写 `supportsMultipart()`（返回 `true`）及 4 个分块方法。
2. 在 `CosStorageServiceTest` 同级的存储单元测试中补齐初始化（含 `Content-Disposition`）、分块预签名参数、按 `partNumber` 排序合并与 404 幂等中止用例；上层 `MultipartUploadService`、`FileStorageController` 及前端无需改动。
