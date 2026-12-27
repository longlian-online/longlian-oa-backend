# 通知与邮件投递技术设计

本文件说明后端通知体系的分类边界、总体架构、交互时序、核心类设计、Outbox 投递协议、前端消费契约以及扩展指南。

---

## 一、背景与通知分类

系统将异步通知严格划分为**协作通知**与**系统通知**两类，在存储、开关策略与视觉标识上完全隔离：

| 维度 | 协作通知（`CollaborationNotification`） | 系统通知（`SystemEmail` / 强制邮件） |
| --- | --- | --- |
| **定位** | 日常业务协作提醒（任务流推进、待审单据、负责人变更等） | 平台/账号/成员资格等关键状态必达通知 |
| **站内通知** | 写入 `user_notification` 表，在站内通知列表展示并支持未读/已读 | 不写入 `user_notification`，不进站内列表 |
| **个人设置开关** | 受 `user.config` 四层串联门控：`emailNotificationsEnabled` → `notificationKinds` → `organizationNotifications[orgId].emailNotificationsEnabled` → `organizationNotifications[orgId].notificationKinds` | **无开关，强制发送**（即使关闭全局邮件开关仍投递） |
| **Outbox 类型** | `OutboxMessageType.INBOX_EMAIL (1)` | 独立业务枚举（如 `GROUP_APPLICATION_APPROVED_EMAIL (3)`） |
| **邮件页脚标识** | 「协作通知」 | 「系统通知」 |
| **典型场景** | `TASK_READY`、`TASK_ASSIGNED`、`TASK_REJECTED`、`TASK_COMPLETED`、`ITEM_COMPLETED`、`JOIN_APPLICATION`、`DELETION_REQUEST`、`PROJECT_LEADER_TRANSFERRED` | 入组申请通过邮件（`GROUP_APPLICATION_APPROVED_EMAIL`） |

> 验证码邮件（登录、注册、找回密码）属于同步/即时的交互验证链路，由 `EmailNotificationService` 与 `EmailVerifyCodeAsyncSender` 直接发送，不走 `outbox_message`。

---

## 二、总体架构与交互时序

所有异步邮件均复用既有 MariaDB `outbox_message` 事务发件箱与 `OutboxDispatcher`（`ScheduledTaskEngine` + Java 21 虚拟线程并发执行），保证业务写库与发信任务的强一致性。

```text
业务 Service / UseCase (@Transactional)
   ├─ 协作通知 ──► InboxNotificationService.createBatch()
   │                  ├─ 写入 user_notification
   │                  └─ InboxEmailOutboxWriter ──► 写入 outbox_message (type = INBOX_EMAIL)
   │
   └─ 系统通知 ──► ApplicationEventPublisher.publishEvent(事务内事件)
                      └─ 同步 @EventListener (usecase/notification)
                           └─ OutboxService.enqueueAll() ──► 写入 outbox_message (独立系统 type)
                                                                       │
                                                                       ▼ (事务提交后由 OutboxDispatchTask 调度)
                                                             OutboxDispatcher (虚拟线程并发投递)
                                                               ├─ INBOX_EMAIL ──► InboxEmailOutboxHandler (校验个人开关)
                                                               └─ 独立系统类型 ──► 对应 OutboxHandler (强制发送)
```

### 整体交互时序图

```mermaid
sequenceDiagram
    autonumber
    actor User as 业务触发方 / 管理员
    participant Biz as "业务 Service / UseCase"
    participant Inbox as "InboxNotificationService"
    participant Listener as "系统通知 @EventListener"
    participant DB as "MariaDB (业务表 / user_notification / outbox_message)"
    participant Dispatch as "OutboxDispatcher & Handler"
    participant Registry as "CollaborationNotificationRegistry"
    participant Mail as "SmtpMailClient (热连接池)"
    actor Receiver as 收件人 / 前端

    rect rgb(240, 249, 255)
        Note over User,DB: 1. 协作通知同事务落库
        User->>Biz: 触发协作动作（如分配任务、转移负责人）
        Biz->>Inbox: createBatch(notifications)
        Inbox->>DB: INSERT user_notification
        Inbox->>DB: INSERT outbox_message (INBOX_EMAIL, dedupeKey=notificationId)
    end

    rect rgb(245, 247, 250)
        Note over User,DB: 2. 系统通知同事务落库（以入组通过为例）
        User->>Biz: 审批通过入组申请
        Biz->>DB: 创建用户/成员并更新申请状态
        Biz->>Listener: publishEvent(GroupApplicationApprovedEvent)
        Listener->>DB: INSERT outbox_message (GROUP_APPLICATION_APPROVED_EMAIL, dedupeKey=applicationId)
    end

    rect rgb(254, 249, 239)
        Note over DB,Mail: 3. 事务外异步投递（虚拟线程并发）
        Dispatch->>DB: OutboxDispatchTask 抢占到期消息 (PROCESSING)
        alt INBOX_EMAIL
            Dispatch->>DB: 校验 user.config 四层邮件开关（全局总开关→全局类型→组织总开关→组织类型）
            Dispatch->>Registry: resolve(orgId, refs) 生成统一文案与 targetPath
            Dispatch->>Mail: 发送「协作通知」邮件（链接 /go?orgId=...&target=...）
        else 系统通知（如 GROUP_APPLICATION_APPROVED_EMAIL）
            Dispatch->>DB: 读取组织与收件人邮箱（跳过开关检查）
            Dispatch->>Mail: 发送「系统通知」邮件（链接 /dashboard）
        end
        Dispatch->>DB: 回写状态为 SENT / SKIPPED / FAILED 或退避重试
    end

    rect rgb(240, 253, 244)
        Note over Receiver,Registry: 4. 前端消费与外链跳转
        Receiver->>Biz: GET /app/notifications/collaboration-kinds
        Biz->>Registry: listKinds() 返回可配置协作通知目录
        Receiver->>Biz: GET /app/notifications
        Biz->>Registry: resolve() 返回 label / message / targetPath / avatarFallback
        Receiver->>Mail: 点击邮件 /go?orgId=...&notificationId=...&target=...
        Receiver->>Receiver: 切换组织、标记已读并安全跳转站内 target
    end
```

---

## 三、核心类设计与包组织

协作通知遵循「**内核稳定，扩展下沉**」的包组织原则：入口与编排契约位于 `usecase/notification/`，随类型增长的策略实现收敛至 `usecase/notification/spec/`。

```mermaid
classDiagram
    class NotificationController {
        +collaborationKinds() List~CollaborationNotificationKindVO~
        +list() NotificationPageVO
        +status() NotificationStatusVO
        +read() NotificationReadVO
        +readAll() NotificationReadAllVO
    }

    class InboxNotificationService {
        +listCollaborationKinds() List~CollaborationNotificationKindMetaBO~
        +list() NotificationPageResultBO
        +createBatch()
    }

    class CollaborationNotificationRegistry {
        -Map~InboxNotificationKind, CollaborationNotificationSpec~ specs
        +listKinds() List~CollaborationNotificationKindMetaBO~
        +resolve(orgId, refs) Map~Long, NotificationResolvedSourceBO~
    }

    class CollaborationNotificationSpec {
        <<interface>>
        +kind() InboxNotificationKind
        +label() String
        +preferenceHint() String
        +resolve(orgId, sourceIds) Map~Long, NotificationResolvedSourceBO~
    }

    class TaskNotificationQuerySupport {
        <<spec subpackage>>
        +loadTasks()
        +loadItems()
        +loadEnabledProjects()
        +loadNodes()
    }

    class AbstractTaskInstanceNotificationSpec {
        <<spec subpackage>>
        #formatMessage(project, item, slot) String
    }

    class InboxEmailOutboxHandler {
        +type() OutboxMessageType
        +deliver(message, executeTime)
    }

    class GroupApplicationApprovedEmailOutboxHandler {
        +type() OutboxMessageType
        +deliver(message, executeTime)
    }

    NotificationController --> InboxNotificationService
    InboxNotificationService --> CollaborationNotificationRegistry
    InboxEmailOutboxHandler --> CollaborationNotificationRegistry : 复用统一文案与 targetPath
    CollaborationNotificationRegistry o-- CollaborationNotificationSpec : 启动校验全枚举覆盖
    CollaborationNotificationSpec <|.. AbstractTaskInstanceNotificationSpec
    CollaborationNotificationSpec <|.. TaskRejectedNotificationSpec
    CollaborationNotificationSpec <|.. ItemCompletedNotificationSpec
    CollaborationNotificationSpec <|.. JoinApplicationNotificationSpec
    CollaborationNotificationSpec <|.. DeletionRequestNotificationSpec
    CollaborationNotificationSpec <|.. ProjectLeaderTransferredNotificationSpec
    AbstractTaskInstanceNotificationSpec <|-- TaskReadyNotificationSpec
    AbstractTaskInstanceNotificationSpec <|-- TaskAssignedNotificationSpec
    AbstractTaskInstanceNotificationSpec <|-- TaskCompletedNotificationSpec
    AbstractTaskInstanceNotificationSpec --> TaskNotificationQuerySupport
```

### 架构守护规则（由 `ArchitectureRulesTest` 强制校验）

1. **单向依赖**：`service/` 层禁止反向依赖 `usecase/`。需要触发系统通知的 `service/` 通过 Spring `ApplicationEventPublisher` 发布事务内事件，由 `usecase/notification` 中的监听器订阅并落库 Outbox。
2. **严禁同步发信**：同步 `@EventListener` 运行在发布方数据库事务内，严禁直接调用 `SmtpMailClient` 或其他远程 IO 客户端；必须先写入 `outbox_message`，由 `OutboxDispatcher` 在事务外异步投递。
3. **注册全覆盖校验**：`CollaborationNotificationRegistry` 在构造阶段校验 `InboxNotificationKind.values()` 的每个枚举均有且仅有一个 `CollaborationNotificationSpec` Bean 注册，缺失或重复直接 fail-fast。
4. **自触发统一过滤**：`InboxNotificationService.createBatch()` 强制接收 `actorUserId`（无登录触发者如新用户注册入组时为 `null`），并在写库与入队前统一过滤 `recipientUserId == actorUserId` 的协作通知，保证触发者与接收者为同一人时不产生站内通知与邮件（含代提交场景，按实际操作人而非被代提交人判定）。

---

## 四、Outbox 投递状态流转与幂等性

```mermaid
stateDiagram-v2
    [*] --> PENDING : 业务事务内 enqueueAll()
    PENDING --> PROCESSING : OutboxDispatchTask 抢占到期租约
    PROCESSING --> SENT : SmtpMailClient.send() 成功
    PROCESSING --> SKIPPED : 抛出 OutboxSkipException（已关开关/无邮箱/来源不可用）
    PROCESSING --> FAILED : 抛出 OutboxPermanentException（Payload 损坏）
    PROCESSING --> PENDING : 运行时异常按 OutboxRetryPolicy.DEFAULT 退避重试（最多 5 次）
    PROCESSING --> FAILED : 达到 5 次上限仍失败
```

### 异常语义与去重索引

- **幂等去重**：`outbox_message` 建有唯一索引 `uk_outbox_message_dedupe (type, dedupe_key)`。
  - **协作通知**：以 `user_notification.id` 作为 `dedupeKey`。
  - **系统通知**：以业务单据主键（如 `applicationId`）或唯一业务键作为 `dedupeKey`，防止重复审批或并发触发导致重复发信。
- **异常处理约定**：
  - `OutboxSkipException` → 终态 `SKIPPED (5)`，不重试（如协作通知被用户关闭、收件人未绑定邮箱、来源资源已删除/停用）。
  - `OutboxPermanentException` → 终态 `FAILED (4)`，不重试（载荷 JSON 无法解析或缺失必要字段）。
  - 其他 `RuntimeException`（如 SMTP 网络抖动）→ 按 `OutboxRetryPolicy.DEFAULT`（最多尝试 5 次，退避间隔 `1m → 5m → 15m → 60m`）退避重试；超过上限转为 `FAILED (4)`。

### 协作通知邮件开关策略（四层串联门控）

协作通知邮件（`INBOX_EMAIL`）的偏好配置复用 `user.config` JSON 列与 `GET/PUT/PATCH /app/user/config` 接口，不新增表结构。顶层与组织层采用同构结构：

```json
{
  "emailNotificationsEnabled": true,
  "notificationKinds": { "TASK_READY": true, "ITEM_COMPLETED": false },
  "organizationNotifications": {
    "10001": { "emailNotificationsEnabled": false },
    "10002": { "emailNotificationsEnabled": true, "notificationKinds": { "TASK_READY": false } }
  }
}
```

- **四层短路顺序**：`InboxEmailOutboxHandler` 投递前按以下顺序逐层校验，任一层显式为 `false` 即抛出 `OutboxSkipException` 跳过（缺省或非布尔值均视为开启，容错 fail-open）：
  1. 全局邮件总开关 `emailNotificationsEnabled` → `收件人已关闭邮件通知`
  2. 全局该类型开关 `notificationKinds.<KIND>` → `收件人已关闭该类型通知`
  3. 组织级邮件总开关 `organizationNotifications.<orgId>.emailNotificationsEnabled` → `收件人已关闭该组织邮件通知`
  4. 组织级该类型开关 `organizationNotifications.<orgId>.notificationKinds.<KIND>` → `收件人已关闭该组织该类型通知`
- **解析与更新约定**：`EmailNotificationPreference` 单次解析 `user.config`，忽略非法 `orgId`（非正整数 `Long`）、非对象节点及未知枚举名；前端可通过 `PATCH /app/user/config`（MariaDB `JSON_MERGE_PATCH`）局部更新单个组织或单个类型，传入 `null` 即可清除对应组织配置。

---

## 五、前端消费契约与 `/go` 外链协议

协作通知采用 **Server-Driven UI** 契约，后端作为唯一事实来源，使后续新增协作通知类型时前端无需改动代码与发版：

1. **动态开关目录**：`GET /app/notifications/collaboration-kinds`（无需 `X-Org-Id`）返回所有已注册协作通知的 `kind`、`label`、`hint`，前端个人设置页据此动态渲染全局与组织级开关列表（`user.config.notificationKinds[kind]` 及 `user.config.organizationNotifications[orgId].notificationKinds[kind]`）。
2. **统一站内信渲染**：`GET /app/notifications` 下发以下通用字段：
   - `label`：协作通知类型中文标签。
   - `message`：服务端统一生成的正文（与邮件正文共用同一套 `Spec` 逻辑；来源不可用时返回 `"通知关联内容已不可访问"`）。
   - `targetPath`：站内跳转相对路径（必须以 `/dashboard/` 开头；来源不可用时为 `null`）。
   - `avatarFallback`：无缩略图时的头像兜底文字（如入组申请申请人首字）。
   - `source`：**已标记 `@Deprecated(forRemoval = true)`**，仅用于旧版前端过渡兼容，全量切换后移除。
3. **通用 `/go` 外链协议**：
   - `InboxEmailLink` 统一输出 `/go?orgId={orgId}&notificationId={notificationId}&target={urlEncodedTargetPath}`。
   - 前端 `/go` 路由校验 `target` 为合法 `/dashboard/` 站内相对路径（防开放重定向），自动完成组织切换、标记已读与跳转；同时保留旧版 `type` 参数解析回退以兼容历史已发送邮件。

---

## 六、邮件模板与安全规范

1. **公共模板加载**：模板加载、`${inboxNotificationPixel}` 像素注入与 `${link}` / `${displayName}` 校验统一复用 `InboxEmailTemplateSupport`。
2. **HTML 转义**：所有动态文本（组织名、企划/项目名、显示名 `longlian.display-name`、跳转链接 `href`）在拼装 HTML 前**必须**经过 `HtmlUtils.htmlEscape(...)`。
3. **模板存放**：HTML 模板统一放在 `app/src/main/resources/templates/`，并在单元测试中覆盖模板渲染、HTML 转义、开关策略（或系统通知强制跳过开关）及各类异常分支。

### SMTP 传输层：热连接复用、并发限流与坏邮箱自愈

所有业务邮件与验证码邮件统一经由 `infra/mail/SmtpMailClient` 投递，底层由包内 `SmtpSessionPool` 管理 Jakarta Mail `Transport` 生命周期（配置前缀 `longlian.mail.*`）：

1. **按需热连接复用与空闲即焚**：同一投递波次内的多封邮件共享已建立 TLS 握手和 `AUTH` 认证的 `Transport` 会话；单条连接连续投递满 `max-messages-per-connection`（默认 `30` 封）或存活满 `max-connection-lifetime-ms`（默认 `60s`）自动轮换；波次结束后闲置满 `idle-timeout-ms`（默认 `10s`）自动关闭，平时保持零常驻连接。若借出的热连接恰好被远端静默断开，自动重连 1 次重发。
2. **并发握手限流**：通过公平 `Semaphore`（`max-connections`，默认 `2`）限制全局并发 SMTP 连接数，防止 `OutboxDispatcher` 虚拟线程瞬时并发建连触发企业邮限流。
3. **多收件人分片与坏邮箱自愈**：`MailMessage` 支持 `to / cc / bcc` 组合及大小写不敏感去重；单封收件人超出 `max-recipients-per-mail`（默认 `25`）时自动拆片投递；群发遇到 `SendFailedException` 存在局部无效地址时，自动剔除无效地址并对剩余有效收件人立即重发。
4. **错误日志脱敏**：对外抛出的 `MailDeliveryException` 与 `InvalidMailRecipientException` 仅保留异常类型、3 位 SMTP 状态码及无效计数，绝不携带收件人邮箱明文或邮件正文，安全落入 `outbox_message.last_error`。

---

## 七、扩展指南

### 新增协作通知（进站内列表、可配置开关）
1. 在 `InboxNotificationKind` 增加枚举值（同步更新 `db/schema.sql` 中 `user_notification.kind` 的注释）。
2. 在 `usecase/notification/spec/` 新增 `CollaborationNotificationSpec` 实现类并注册为 Spring Bean，集中声明 `kind`、`label`、`preferenceHint` 及来源解析出的 `message`、`targetPath`、`imageResourceIds` / `avatarFallback`。
3. 在业务编排层（`usecase/` 或通过事务内事件解耦的监听侧，禁止 `service/` 直接新增对 `usecase/` 的依赖）调用 `InboxNotificationService.createBatch(...)` 写入站内通知并自动入队 `INBOX_EMAIL`。
4. 补充 Spec 来源解析、邮件投递及 API 集成测试；前端通过 `GET /app/notifications/collaboration-kinds`、通用 `NotificationVO` 与 `/go?target=...` 自动适配，无需改动前端代码。

### 新增系统通知（不进站内列表、无开关强制发送）
1. 在 `OutboxMessageType` 增加独立枚举值（或规划统一系统邮件类型）。
2. 在业务 `service/` 事务成功节点发布 Spring 事务内事件（不依赖 `usecase/`）。
3. 在 `usecase/notification` 新增 `@EventListener`（同事务写 `outbox_message`）、`OutboxHandler`（不检查用户通知开关）与页脚标为「系统通知」的 HTML 模板。
4. 更新 `OutboxDispatcherTest` 的处理器集合（`OutboxDispatcher` 启动会校验所有 `OutboxMessageType` 均已注册对应 `OutboxHandler`）并补齐单元与 API 落库测试。
