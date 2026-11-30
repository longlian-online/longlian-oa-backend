# 事件总线与组织级 Webhook 技术设计

本文件是实现设计，围绕 [issue #2](https://github.com/longlian-online/longlian-oa-dev/issues/2) 中「事件总线与组织级 Webhook」给出落地方案。若后续在 `docs/requirements.md` 固化需求基线，实现与基线冲突时以基线为准。

---

## 一、背景与定位

当前系统已具备 `/open/v1` 开放接口（`X-Api-Key` 认证、游标分页、`updatedSince` 增量拉取、写接口幂等保护）以及基于 `outbox_message` + `ScheduledTaskEngine`（`OutboxDispatchTask`）的异步投递底座，但尚无统一领域事件总线与组织级 Webhook 订阅能力：

- **轮询痛点**：外部机器人（QQ / Discord）及自动化脚本只能定时轮询 `updatedSince`，存在延迟且易触发 1 分钟限流窗口。
- **能力边界**：
  - 本方案聚焦**组织级事件订阅与异步投递**，推轻量事件载荷（`eventId` + 资源 ID + 核心摘要），消费方按需回查 `/open/v1/**` 获取完整详情与短期预签名文件链接。
  - 替代 `docs/requirements.md` 中未落地的「任务节点 Webhook」，统一收口为「组织级 Webhook + 事件订阅」，并沿用既定的 `X-Longlian-*` 签名协议与 SSRF 防护口径。
  - 不引入独立消息队列（RabbitMQ / Kafka），复用既有 MariaDB Outbox 与 Java 21 虚拟线程基础设施。

---

## 二、总体架构

```text
业务 Service (@Transactional)
   │ 1. 发布标准领域事件
   ▼
DomainEventBus (同事务内同步路由)
   ├─► 写入 domain_event (领域事件表，保存不可变事件快照)
   ├─► 查 webhook_endpoint_event + webhook_endpoint 匹配订阅端点 (Redis 缓存，降级直查)
   ├─► 写入 webhook_delivery (PENDING，关联 domain_event_id)
   └─► 写入 outbox_message (type = ORG_WEBHOOK, dedupeKey = deliveryId)
                                 │
                                 ▼ (事务提交后，OutboxDispatchTask 调度)
                       OutboxDispatcher (虚拟线程并发投递)
                                 │
                                 ▼
                     OrgWebhookOutboxHandler
                       ├─ 读取 webhook_delivery + domain_event + webhook_endpoint
                       ├─ SSRF 校验 + DNS Pinning + 禁止重定向
                       ├─ HMAC-SHA256 签名 (X-Longlian-*)
                       └─ 回写 webhook_delivery 状态 / 退避重试 / 自动熔断
```

### 整体交互时序图

```mermaid
sequenceDiagram
    autonumber
    actor Admin as 组织管理员
    actor Member as 组织成员
    participant App as 业务 Service / OrgWebhookController
    participant Bus as DomainEventBus & Subscriber
    participant DB as MariaDB (业务表 / 事件 / Outbox)
    participant Dispatch as OutboxDispatcher & Handler
    participant Client as WebhookDeliveryClient
    participant Receiver as 外部接收端 (Bot / 服务)
    participant OpenAPI as /open/v1 开放接口

    rect rgb(245, 247, 250)
        Note over Admin,DB: 1. 端点配置阶段
        Admin->>App: POST /orgadmin/webhooks (URL + 订阅事件)
        App->>App: 校验 HTTPS 443 与非内网规则，生成 whsec_ 密钥
        App->>DB: 写入 webhook_endpoint (AES-GCM 密文) + webhook_endpoint_event
        App-->>Admin: 一次性返回明文密钥
    end

    rect rgb(240, 249, 255)
        Note over Member,DB: 2. 业务触发与同事务落库
        Member->>App: 执行业务操作 (如提交任务)
        App->>DB: 更新业务表 (同一 @Transactional)
        App->>Bus: publish(DomainEvent)
        Bus->>DB: 写入 domain_event (不可变事件快照)
        Bus->>DB: 匹配启用中订阅端点 (Redis 缓存 / 降级查库)
        Bus->>DB: 写入 webhook_delivery (PENDING) + outbox_message (ORG_WEBHOOK)
        App-->>Member: 立即返回业务成功 (不等待外部投递)
    end

    rect rgb(254, 249, 239)
        Note over DB,OpenAPI: 3. 异步调度、安全投递与按需回查
        Dispatch->>DB: OutboxDispatchTask 抢占到期租约 (PROCESSING)
        Dispatch->>DB: 读取 webhook_delivery + domain_event + webhook_endpoint
        Dispatch->>Dispatch: 调用 ResourceService 为企划封面签发 7 天 coverUrl
        Dispatch->>Client: 发起投递 (虚拟线程并发)
        Client->>Client: DNS 解析校验防 SSRF + IP 直连 + 禁用重定向
        Client->>Receiver: POST 事件信封 (含 X-Longlian-Signature)
        alt 响应 2xx
            Receiver-->>Client: 200 OK
            Client-->>Dispatch: 投递成功
            Dispatch->>DB: 更新 delivery=SENT，清零连续失败与 first_failure_at
            opt 需要完整提交详情或附件链接
                Receiver->>OpenAPI: 带 X-Api-Key 回查 /open/v1/**
                OpenAPI-->>Receiver: 返回详情 / 短期预签名文件链接
            end
        else 408 / 429 / 5xx / 网络超时
            Receiver-->>Client: 超时或可重试错误
            Dispatch->>DB: 记录 first_failure_at，退避重试 (1m→5m→15m→60m→3h→6h，最长 7 天)
            opt 连续失败超过 7 天
                Dispatch->>DB: 置 webhook_endpoint 为熔断状态并通知管理员
            end
        else 4xx (非 408/429) 或 SSRF 拦截
            Dispatch->>DB: 标记 delivery=FAILED，停止重试
        end
    end

    rect rgb(245, 245, 245)
        Note over Admin,DB: 4. 排障与手动重放
        Admin->>App: 查看投递日志 / 点击重放 failed 记录
        App->>DB: 基于 domain_event 重新入队 outbox_message
    end
```

### 核心设计原则

1. **同事务强一致（Zero Event Loss）**：事件路由与落库在业务 `@Transactional` 提交前完成（`OutboxService.enqueueAll` 使用 `Propagation.MANDATORY`）；业务异常回滚时事件同步回滚，不依赖纯内存 `@TransactionalEventListener(AFTER_COMMIT)` 后再写库。
2. **订阅解耦**：业务 Service 只面向 `DomainEventBus.publish(event)`，不感知具体有哪些组织端点或内部消费者；后续新增审计、自动化规则引擎或外部插件时，只需新增 `DomainEventSubscriber` 实现。
3. **异步隔离与队头防阻塞**：投递走 `OutboxDispatcher`，不阻塞主业务请求；`OutboxDispatcher` 同一批次内的多条消息投递使用虚拟线程并发执行，避免单个慢 Webhook 端点拖慢同批次 `INBOX_EMAIL` 投递。

---

## 三、领域事件总线（Domain Event Bus）

### 1. 标准事件信封（Event Envelope）

所有 Webhook 对外推送的 HTTP JSON 正文采用统一信封：

```json
{
  "eventId": "evt_1894321098765432100",
  "eventType": "task.submitted",
  "occurredAt": "2026-11-30 20:15:00",
  "orgId": "10001",
  "actor": {
    "userId": "20005",
    "nickname": "小王"
  },
  "data": {
    "project": {
      "id": "30001",
      "title": "某漫画汉化",
      "coverUrl": "https://cos.example.com/...?sign=...",
      "coverUrlExpireAt": "2026-12-07 20:15:00"
    },
    "item": { "id": "40002", "title": "第 12 话" },
    "taskInstanceId": "50008",
    "nodeName": "翻译",
    "revision": 3,
    "submissionId": "60012",
    "versionNo": 2,
    "isProxySubmit": false
  }
}
```

- **标识字段字符串化**：`eventId`、`orgId` 及所有资源 ID 统一序列化为字符串，避免外部 JS/TS 消费方解析 64 位整数时出现精度丢失。
- **关联实体自描述（ID + 名称/昵称/封面摘要）**：对于 `projectType`、`project`、`item`、`taskTemplate`、人员（`creator` / `assignee` / `previousAssignee` / `requester`）及枚举型字段（`applicationType` / `targetType`），统一携带 `{ "id": "...", "name": "..." }`（或 `{ "userId": "...", "nickname": "..." }`）及可读枚举名，**不暴露裸 `typeId` / `creatorId` 等孤立数字 ID**。消费方（如 QQ/Discord 播报机器人）无需额外回查 `/open/v1` 即可直接渲染消息；仅大字段（提交表单详情、附件读取链接等）按需回查 `/open/v1`。
- **企划封面 7 天预签名链接**：`project` 对象固定携带 `coverUrl` 与 `coverUrlExpireAt`（无封面时均为 `null`）。`domain_event` 中保存企划 `coverFileId` 引用，由 `OrgWebhookOutboxHandler` 在**实际投递（及重试/重放）时**调用 `ResourceService` 签发有效期 **7 天**的读取链接（使用原图封面而非缩略图，便于群机器人卡片展示），确保即使在重试期第 6 天投递成功，消费方拿到的仍是完整 7 天有效期的封面链接。
- **时间格式**：沿用全站约定 `yyyy-MM-dd HH:mm:ss`（或按需统一 ISO-8601，需在开放文档中明确）。
- **`actor` 口径**：系统自动触发（如前置阶段完成后自动解锁 `task.unlocked`）时 `actor` 可为 `null` 或标明触发动作人；用户无昵称时 `nickname` 显式为 `null`。

### 2. 首批事件目录与触发锚点

> **术语说明**：系统内「企划」对应 `project` 表，「项目」对应 `item` 表。事件命名按实体精确区分 `project.*` 与 `item.*`，与 `/open/v1/projects/{id}/items` 保持一致。

| 事件类型 | 语义 | 触发锚点（现有 Service） | `data` 核心字段 |
| --- | --- | --- | --- |
| `task.claimed` | 任务被接取 | `TaskInstanceServiceImpl` / `TaskInstanceCommandHandler` | `project{id, title, coverUrl, coverUrlExpireAt}`, `item{id, title}`, `taskInstanceId`, `nodeName`, `assignee{userId, nickname}`, `revision` |
| `task.unlocked` | 前置并行组完成，后续节点解锁 | `TaskInstanceServiceImpl`（与 `TASK_READY` 通知同源） | `project{id, title, coverUrl, coverUrlExpireAt}`, `item{id, title}`, `tasks[{taskInstanceId, nodeName, assignee}]`, `unlockedAt` |
| `task.submitted` | 产生有效提交（含普通提交与代提交） | `TaskInstanceServiceImpl` | `project{id, title, coverUrl, coverUrlExpireAt}`, `item{id, title}`, `taskInstanceId`, `nodeName`, `submissionId`, `versionNo`, `revision`, `isProxySubmit` |
| `task.rejected` | 任务被打回 | `TaskInstanceServiceImpl`（与 `TASK_REJECTED` 通知同源） | `project{id, title, coverUrl, coverUrlExpireAt}`, `item{id, title}`, `taskInstanceId`, `nodeName`, `assignee{userId, nickname}`, `submissionId`, `reviewComment`, `revision` |
| `task.abandoned` | 接取人放弃任务 | `TaskInstanceServiceImpl` | `project{id, title, coverUrl, coverUrlExpireAt}`, `item{id, title}`, `taskInstanceId`, `nodeName`, `previousAssignee{userId, nickname}`, `revision` |
| `project.created` | 新建企划 | `ProjectServiceImpl` | `projectId`, `title`, `coverUrl`, `coverUrlExpireAt`, `projectType{id, name}`, `creator{userId, nickname}` |
| `item.created` | 新建项目 | `ItemServiceImpl` | `project{id, title, coverUrl, coverUrlExpireAt}`, `itemId`, `title`, `taskTemplate{id, name}`, `creator{userId, nickname}` |
| `item.completed` | 项目全部完成/标记完成 | `TaskInstanceServiceImpl` / `ItemServiceImpl`（与 `ITEM_COMPLETED` 同源） | `project{id, title, coverUrl, coverUrlExpireAt}`, `item{id, title}`, `completedAt` |
| `member.join_applied` | 提交入组申请 | `UserServiceImpl`（与 `JOIN_APPLICATION` 同源） | `applicationId`, `applicationType`（如 `register` / `join`）, `username`, `nickname` |
| `deletion.requested` | 提交企划/项目删除申请 | `DeletionRequestServiceImpl`（与 `DELETION_REQUEST` 同源） | `requestId`, `targetType`（`project` / `item`）, `targetId`, `project{id, title, coverUrl, coverUrlExpireAt}`, `targetTitle`, `reason`, `requester{userId, nickname}` |

### 3. Java 抽象接口

- `DomainEvent`：统一封装 `eventId`、`orgId`、`eventType`、`occurredAt`、`actor`、`data`。
- `DomainEventBus`：`void publish(DomainEvent event)`，在当前事务内先将事件持久化到 `domain_event` 表，再依次调用所有 `DomainEventSubscriber.onEvent(event)`。
- `OrgWebhookEventSubscriber`：
  1. 通过 `webhook_endpoint_event` 与 `webhook_endpoint` 读取当前 `orgId` 下订阅了 `event.getEventType()`（或通配符 `"*"`）且 `status = 1` 的端点（优先读 Redis 缓存，未命中查库回填，端点或订阅变更时主动失效缓存；Redis 故障时降级直查数据库）。
  2. 批量生成 `WebhookDelivery`（`PENDING`，关联 `domainEventId`）和 `OutboxMessage`（`type = ORG_WEBHOOK`，`dedupeKey = deliveryId`，`payload = {"deliveryId": ..., "orgId": ...}`）并写入。

### 4. 核心类图

```mermaid
classDiagram
    class DomainEvent {
        +Long id
        +Long orgId
        +String eventType
        +Long actorId
        +String actorNickname
        +String resourceType
        +Long resourceId
        +Map~String, Object~ payload
        +LocalDateTime occurredAt
    }

    class DomainEventBus {
        <<interface>>
        +publish(DomainEvent event) void
    }

    class DomainEventBusImpl {
        -DomainEventMapper domainEventMapper
        -List~DomainEventSubscriber~ subscribers
        +publish(DomainEvent event) void
    }

    class DomainEventSubscriber {
        <<interface>>
        +onEvent(DomainEvent event) void
    }

    class OrgWebhookEventSubscriber {
        -WebhookEndpointService endpointService
        -WebhookDeliveryService deliveryService
        -OutboxService outboxService
        +onEvent(DomainEvent event) void
    }

    class OutboxService {
        <<interface>>
        +enqueueAll(List~OutboxMessage~ messages) void
    }

    class OutboxDispatcher {
        -Map~OutboxMessageType, OutboxHandler~ handlers
        -OutboxMessageMapper mapper
        -ExecutorService virtualThreadExecutor
        +dispatch(LocalDateTime executeTime) void
    }

    class OutboxHandler {
        <<interface>>
        +type() OutboxMessageType
        +retryPolicy() OutboxRetryPolicy
        +deliver(OutboxMessage message, LocalDateTime executeTime) void
    }

    class OutboxRetryPolicy {
        <<interface>>
        +nextRetryAt(OutboxMessage message, LocalDateTime executeTime) Optional~LocalDateTime~
    }

    class OrgWebhookOutboxHandler {
        -WebhookDeliveryService deliveryService
        -WebhookEndpointService endpointService
        -DomainEventMapper domainEventMapper
        -ResourceService resourceService
        -WebhookDeliveryClient deliveryClient
        +type() OutboxMessageType
        +retryPolicy() OutboxRetryPolicy
        +deliver(OutboxMessage message, LocalDateTime executeTime) void
    }

    class WebhookDeliveryClient {
        -WebhookSecretEncryptor secretEncryptor
        +send(String url, String secretCiphertext, String eventType, String deliveryId, String body) WebhookHttpResult
    }

    class OrgWebhookController {
        -WebhookEndpointService endpointService
        -WebhookDeliveryService deliveryService
        +list()
        +create()
        +update()
        +rotateSecret()
        +delete()
        +testPing()
        +listDeliveries()
        +replayDelivery()
    }

    DomainEventBus <|.. DomainEventBusImpl
    DomainEventBusImpl --> DomainEvent : persists
    DomainEventBusImpl o-- DomainEventSubscriber : notifies
    DomainEventSubscriber <|.. OrgWebhookEventSubscriber
    OrgWebhookEventSubscriber --> OutboxService : enqueues
    OutboxDispatcher o-- OutboxHandler : dispatches
    OutboxHandler --> OutboxRetryPolicy : provides
    OutboxHandler <|.. OrgWebhookOutboxHandler
    OrgWebhookOutboxHandler --> WebhookDeliveryClient : sends via
    OrgWebhookController --> OutboxService : replay enqueues
```

---

## 四、数据模型设计（`db/schema.sql`）

遵循 Atlas 声明式管理与无外键规范，落地时走 `db/schema.sql` → `./db/migrate.sh` → `generator` 流程。

### 1. `domain_event` — 领域事件表

```sql
CREATE TABLE `domain_event` (
  `id` bigint NOT NULL COMMENT "事件ID（对外映射为 evt_<id>）",
  `org_id` bigint NOT NULL COMMENT "所属组织ID",
  `event_type` varchar(64) NOT NULL COMMENT "事件类型，如 task.submitted",
  `actor_id` bigint NULL COMMENT "触发人ID（系统自动触发时为空）",
  `actor_nickname` varchar(50) NULL COMMENT "触发人昵称快照",
  `resource_type` varchar(32) NOT NULL COMMENT "主资源类型，如 task_instance / item / project",
  `resource_id` bigint NOT NULL COMMENT "主资源ID",
  `payload` json NOT NULL COMMENT "事件 data 快照（JSON对象）",
  `occurred_at` datetime NOT NULL COMMENT "事件发生时间",
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  INDEX `idx_domain_event_org_created` (`org_id`, `created_at`, `id`),
  INDEX `idx_domain_event_org_type` (`org_id`, `event_type`, `created_at`)
) CHARSET utf8mb4 COLLATE utf8mb4_unicode_520_ci COMMENT "领域事件表（不可变事件流水）";
```

- **不可变事件流水**：事件一旦发生即落库保存不可变快照；同一事件命中多个 Webhook 端点时共享同一条 `domain_event`，不在每条投递记录中重复存储正文。同时为后续内部订阅者（审计、规则引擎等）提供统一事件源。

### 2. `webhook_endpoint` — 组织级 Webhook 订阅端点表

```sql
CREATE TABLE `webhook_endpoint` (
  `id` bigint NOT NULL COMMENT "端点ID",
  `org_id` bigint NOT NULL COMMENT "所属组织ID",
  `name` varchar(50) NOT NULL COMMENT "端点名称",
  `url` varchar(500) NOT NULL COMMENT "投递地址（仅公网 HTTPS 443）",
  `secret_encrypted` varchar(255) NOT NULL COMMENT "HMAC-SHA256 签名密钥（AES-GCM 加密存储）",
  `status` tinyint NOT NULL DEFAULT 1 COMMENT "状态 1-启用 0-停用 2-连续失败熔断",
  `consecutive_failures` int NOT NULL DEFAULT 0 COMMENT "连续失败次数",
  `first_failure_at` datetime NULL COMMENT "本轮连续失败首次发生时间，任一投递成功时清零",
  `last_delivered_at` datetime NULL COMMENT "最近一次投递时间",
  `last_status_code` int NULL COMMENT "最近一次 HTTP 状态码",
  `creator_id` bigint NOT NULL COMMENT "创建人ID",
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted_at` datetime NULL COMMENT "软删除时间",
  PRIMARY KEY (`id`),
  INDEX `idx_webhook_endpoint_org_status` (`org_id`, `deleted_at`, `status`)
) CHARSET utf8mb4 COLLATE utf8mb4_unicode_520_ci COMMENT "组织级 Webhook 订阅端点表";
```

- **密钥保护**：因签名需使用密钥原文计算 HMAC，不能单向哈希，采用服务端配置主密钥做 AES-GCM 对称加密落库；管理接口永不回传密钥原文，仅在创建或轮换密钥时**一次性展示**（`whsec_` 前缀 + 32 字节随机串）。
- **数量上限**：按组织限制启用/总端点数（配置项 `longlian.webhook.max-endpoints-per-org`，默认 10），防止单个组织配置过多端点放大投递负载。

### 3. `webhook_endpoint_event` — Webhook 端点订阅事件表

```sql
CREATE TABLE `webhook_endpoint_event` (
  `id` bigint NOT NULL COMMENT "订阅关系ID",
  `org_id` bigint NOT NULL COMMENT "所属组织ID",
  `endpoint_id` bigint NOT NULL COMMENT "Webhook 端点ID",
  `event_type` varchar(64) NOT NULL COMMENT "订阅的事件类型（如 task.submitted 或 *）",
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE INDEX `uk_webhook_endpoint_event` (`endpoint_id`, `event_type`),
  INDEX `idx_webhook_endpoint_event_org_type` (`org_id`, `event_type`, `endpoint_id`)
) CHARSET utf8mb4 COLLATE utf8mb4_unicode_520_ci COMMENT "Webhook 端点订阅事件表";
```

- **关系表替代 JSON**：订阅事件类型不以 JSON 数组存放在 `webhook_endpoint` 中，通过独立关系表与联合索引 `idx_webhook_endpoint_event_org_type` 直接检索订阅某事件的端点，编辑订阅时按端点全量 diff 或先删后插更新。

### 4. `webhook_delivery` — Webhook 投递记录与日志表

```sql
CREATE TABLE `webhook_delivery` (
  `id` bigint NOT NULL COMMENT "投递记录ID",
  `org_id` bigint NOT NULL COMMENT "所属组织ID",
  `endpoint_id` bigint NOT NULL COMMENT "目标端点ID",
  `domain_event_id` bigint NOT NULL COMMENT "关联领域事件ID",
  `event_type` varchar(64) NOT NULL COMMENT "冗余事件类型（便于投递日志按类型筛选）",
  `status` tinyint NOT NULL DEFAULT 1 COMMENT "1-PENDING 2-PROCESSING 3-SENT 4-FAILED 5-SKIPPED",
  `attempt_count` int NOT NULL DEFAULT 0 COMMENT "已尝试投递次数",
  `http_status` int NULL COMMENT "最近一次响应 HTTP 状态码",
  `duration_ms` int NULL COMMENT "最近一次请求耗时(ms)",
  `response_snippet` varchar(500) NULL COMMENT "最近一次响应正文摘要（截断）",
  `last_error` varchar(500) NULL COMMENT "最近一次失败或跳过原因",
  `next_retry_at` datetime NULL COMMENT "下次重试时间",
  `delivered_at` datetime NULL COMMENT "投递成功时间",
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE INDEX `uk_webhook_delivery_endpoint_event` (`endpoint_id`, `domain_event_id`),
  INDEX `idx_webhook_delivery_org_created` (`org_id`, `created_at`, `id`),
  INDEX `idx_webhook_delivery_endpoint_status` (`endpoint_id`, `status`, `created_at`)
) CHARSET utf8mb4 COLLATE utf8mb4_unicode_520_ci COMMENT "Webhook 投递记录表";
```

- **三表协同原因**：
  - `domain_event` 保存不可变事件快照；`outbox_message` 负责通用异步调度、租约抢占与退避重试；`webhook_delivery` 负责面向组织管理员的**投递状态、耗时/状态码追踪与手动重放**。
  - 新增 `WebhookDeliveryCleanupTask`（走 `ScheduledTaskEngine`），按保留期（如 30 天）定期物理清理历史 `webhook_delivery` 与 `domain_event` 记录。

### 5. `OutboxMessageType` 与重试策略扩展

- 在 `OutboxMessageType` 枚举新增 `ORG_WEBHOOK(2, "组织 Webhook")`。
- 新增 `OrgWebhookOutboxHandler implements OutboxHandler` 处理该类型消息。
- **按类型区分 Outbox 重试策略**：在 `OutboxHandler` 上引入 `OutboxRetryPolicy`（默认保留 `INBOX_EMAIL` 原有的最多 5 次、`1m → 5m → 15m → 60m` 策略不变）；`ORG_WEBHOOK` 采用「**最长 7 天窗口 + 封顶 6 小时**」策略。

---

## 五、投递协议、安全与稳定性保障

### 1. HTTP 请求头与 HMAC 签名

- **Method & Content-Type**：`POST`，`Content-Type: application/json; charset=utf-8`，`User-Agent: Longlian-OA-Webhook/1.0`
- **请求头**：
  - `X-Longlian-Event`：事件类型（如 `task.submitted`）
  - `X-Longlian-Delivery`：投递记录 ID（或 `eventId`，供接收端做幂等去重）
  - `X-Longlian-Timestamp`：Unix 秒级时间戳
  - `X-Longlian-Signature`：`sha256=` + `HMAC-SHA256(secret, "{timestamp}.{rawJsonBody}")`（十六进制小写）

### 2. SSRF 防护（配置校验 + 投递前运行时校验）

1. **配置校验**：仅允许 `https://`（默认 `443` 端口，禁止自定义端口），禁止 URL 携带 `userinfo`（`user:pass@`）。
2. **投递前 DNS 解析与连接锁定（防 DNS Rebinding）**：
   - 投递前显式解析目标域名全部 `InetAddress`（A / AAAA）；
   - 逐一校验并拒绝私网（RFC 1918）、环回（`127.0.0.0/8`、`::1`）、链路本地（`169.254.0.0/16` 云元数据）、CGNAT（`100.64.0.0/10`）、IPv6 ULA（`fc00::/7`）及多播/未指定地址；
   - 使用已校验通过的 IP 建立连接（同时保留原始域名用于 TLS SNI 与 `Host` 头），确保 DNS 解析结果与实际连接 IP 一致。
3. **连接与资源限制**：
   - **禁止跟随重定向**（`Redirect.NEVER`），避免通过 `302` 跳转到内网地址；
   - 连接超时 3s、请求总超时 10s；
   - 响应体最多读取前 4KB，截断保存前 500 字符到 `response_snippet`，防止大响应体引发内存溢出。

### 3. 重试、跳过与自动熔断

- **成功**：HTTP `200..299` → 更新 `webhook_delivery` 为 `SENT`，清零端点 `consecutive_failures` 与 `first_failure_at`。
- **可重试失败（最长 7 天，封顶每 6 小时）**：连接/读取超时、网络异常、HTTP `408` / `429` / `5xx` → 抛出普通 `RuntimeException`，由 `OutboxDispatcher` 按 `ORG_WEBHOOK` 专属退避序列调度：
  - **退避间隔**：`1m → 5m → 15m → 60m → 3h → 6h → 6h ...`（第 6 次起封顶 **每 6 小时触发一次**）；
  - **最长持续时间**：以 `outbox_message.created_at + 7 天` 为截止窗口；若下一次重试时间 `nextRetryAt` 超过 `created_at + 7 天`，则停止重试并将该条 `outbox_message` 与 `webhook_delivery` 标记为 `FAILED`。
- **永久失败**：HTTP `4xx`（除 `408`/`429` 外）或 SSRF 校验拦截 → 抛出 `OutboxPermanentException`，立即停止重试并更新为 `FAILED`。
- **跳过**：投递时发现端点已停用或已软删除 → 抛出 `OutboxSkipException`，更新为 `SKIPPED`。
- **超过 7 天自动熔断**：每次失败记录 `first_failure_at`（若为空则写入当前时间）。当某端点**持续失败超过 7 天**（`now > first_failure_at + 7 天` 且期间无任何 `2xx` 成功）或单条消息因超过 7 天窗口终态失败时，自动将 `webhook_endpoint.status` 置为 `2（连续失败熔断）` 并清除订阅缓存，暂停后续新事件入队，同时向组织管理员/所有者发送站内通知。管理员排查修复后可手动重新启用端点，并对失败记录执行重放。

### 4. 调度延迟优化

- 当前 `OutboxDispatchTask` 每 15 秒执行一次且单线程串行 `deliver()`。建议：
  - `OutboxDispatcher` 同一批次内的多条消息先分别完成数据库租约抢占，再通过虚拟线程并发执行 `handler.deliver(...)`，最后各自回写结果；
  - 可将 `OutboxDispatchTask` 调度间隔调整为 5 秒（配合分布式锁防止多节点重复拉取），满足群机器人准实时播报体验。

---

## 六、管理端接口与前端设计

### 1. 后端接口（`controller/orgadmin/OrgWebhookController`）

沿用 `orgadmin` 规范（`X-Org-Id` + `@PreAuthorize` 校验 `OWNER` / `ADMIN`），所有操作严格校验 `endpoint.orgId == currentOrgId`：

| 方法与路径 | 说明 |
| --- | --- |
| `GET /orgadmin/webhooks` | 查询本组织 Webhook 端点列表（不返回密钥明文） |
| `POST /orgadmin/webhooks` | 创建端点（校验 URL 与事件白名单，创建响应**一次性返回**明文密钥） |
| `PUT /orgadmin/webhooks/{id}` | 编辑名称、URL、订阅事件、启停状态 |
| `POST /orgadmin/webhooks/{id}/rotate-secret` | 轮换签名密钥（返回新明文密钥，旧密钥立即失效） |
| `DELETE /orgadmin/webhooks/{id}` | 软删除端点 |
| `POST /orgadmin/webhooks/{id}/test` | 发送 `webhook.ping` 测试事件，同步返回状态码、耗时与错误摘要 |
| `GET /orgadmin/webhooks/{id}/deliveries` | 分页查看投递日志（支持按 `status`、`eventType` 筛选） |
| `POST /orgadmin/webhooks/deliveries/{deliveryId}/replay` | 手动重放单条 `FAILED` / `SKIPPED` 投递记录（重新入队 `outbox_message`） |

### 2. 前端界面（`longlian-oa-frontend/src/pages/dashboard/org-admin/`）

在组织管理侧边栏新增「Webhook」管理页面：
- **端点列表**：展示名称、URL、订阅事件标签、状态（启用 / 停用 / 熔断告警）、最近投递状态码与时间；提供「测试连通性」「编辑」「投递日志」「轮换密钥」「启用/停用」「删除」操作。
- **创建/编辑弹窗**：事件类型分组多选（任务流转 / 企划与项目 / 组织治理）；创建或轮换密钥后弹出一次性复制弹窗（复用 `OpenAPI 密钥` 的一次性展示交互）。
- **投递日志抽屉**：展示时间、事件类型、`eventId`、状态徽章、HTTP 状态码、耗时；支持展开查看 Payload 快照与响应摘要，失败/跳过记录支持一键「重放」。

---

## 七、分期实施建议

1. **PR 1（基础设施与模型）**：`db/schema.sql` 新增 `domain_event`、`webhook_endpoint`、`webhook_endpoint_event`、`webhook_delivery` + Atlas 迁移 + `generator` 生成；`DomainEventBus` 抽象、`WebhookDeliveryClient`（含 SSRF/DNS Pinning/HMAC 签名单测）、`OutboxDispatcher` 虚拟线程并发优化与 `OrgWebhookOutboxHandler`。
2. **PR 2（业务事件埋点）**：在任务流转、企划/项目创建与完成、入组申请、删除申请等 Service 中接入 `domainEventBus.publish(...)`，补齐单元与 API 集成测试。
3. **PR 3（管理端 API 与前端 UI）**：`OrgWebhookController`（CRUD、Ping、日志、重放）+ 前端组织管理「Webhook」页面。

---

## 八、已确认决策

1. **事件命名对齐**：严格按照系统实体拆分，区分 `project.*`（企划）与 `item.*`（项目）。
2. **密钥生成方式**：由服务端随机生成 `whsec_` 前缀密钥，创建与轮换时一次性返回明文，服务端 AES-GCM 加密存储。
3. **与任务节点 Webhook 的关系**：由「组织级 Webhook + 事件订阅」统一替代 `docs/requirements.md` 中未落地的原子任务节点 Webhook，不再在原子任务/工作流节点上单独配置 Webhook；后续落地需求基线时同步清理 `docs/requirements.md` 中节点级 Webhook 描述。
4. **群机器人 `@人` 扩展**：本期暂不做成员外部账号标识（QQ / Discord ID）映射，事件仅透出 `userId` 与 `nickname`。
