# 通知与邮件投递技术设计

本文档说明白箱后端通知体系的分类边界、**声明式邮件群发机制**、端到端时序、Outbox 分片幂等设计、SMTP 热连接池、前后端 `/go` 已读联动契约以及新通知接入指南（Cookbook）。

---

## 一、三类通知通道总览

系统按业务定位将邮件与通知划分为三条互不干扰的通道：

| 维度 | 协作通知（`CollaborationNotification`） | 系统通知（`SystemEmail` / 强制邮件） | 验证码邮件（即时交互） |
| --- | --- | --- | --- |
| **业务定位** | 日常协作推进提醒（任务流转、负责人变更、待审申请） | 账号与成员资格等关键状态必达通知 | 登录、注册、找回密码、绑定邮箱即时验证 |
| **站内收件箱** | **写入** `user_notification` 表，每人一条独立未读/已读记录 | **不写入** `user_notification`，不进站内列表 | **不写入** `user_notification` |
| **个人通知开关** | 受 `user.config` 四层串联开关控制（可全局/按组织/按类型关闭） | **无开关，强制发送** | **无开关，强制发送** |
| **邮件合封策略** | 由 `CollaborationNotificationSpec` **声明式控制**（单发 / 公开群发 / 密送群发） | 由对应 `OutboxHandler` 控制 | 逐人即时单发 |
| **Outbox 类型** | 单发：`INBOX_EMAIL (1)`；群发：`INBOX_GROUP_EMAIL (4)` | 独立业务枚举（如 `GROUP_APPLICATION_APPROVED_EMAIL (3)`） | 不走 Outbox，`@Async` 直接调用 `SmtpMailClient` |
| **邮件页脚标识** | 「协作通知」 | 「系统通知」 | 验证码模板专属说明 |

---

## 二、协作通知的声明式邮件群发机制（核心设计）

### 1. 一句话心智模型

> **站内通知按人存，邮件发件箱按策略合，投递前按个人开关筛，只剩一人自动退回单发。**

1. **站内信永远按人独立落库**：无论通知发给 1 个人还是 20 个管理员，`user_notification` 表始终每人插入 1 条记录，确保每个人的站内未读红点与已读时间互不影响。
2. **邮件是否合封由通知 `Spec` 一行代码声明**：业务调用方统一调用 `InboxNotificationService.createBatch(...)`，无需关心底层怎么发邮件；`InboxEmailOutboxWriter` 读取各通知类型声明的 `EmailGroupingPolicy` 自动决定拆单单发还是合封群发。

### 2. 三种邮件投递策略对照表

在 `CollaborationNotificationSpec#emailGroupingPolicy()` 中声明，默认值为 `INDIVIDUAL`：

| 策略枚举 | 适用业务场景 | Outbox 落库类型 | 邮件收件人头（Header） | 邮件 `/go` 跳转链接与自动标已读方式 | 当前接入的通知类型 |
| --- | --- | --- | --- | --- | --- |
| **`INDIVIDUAL`**（默认） | 针对单个执行人或单一负责人的个人事项 | 每人 1 条 `INBOX_EMAIL (1)` | 独立 `To: 个人邮箱` | 携带个人 `notificationId` → 前端调 `PUT /app/notifications/{id}/read` | `TASK_READY`、`TASK_ASSIGNED`、`TASK_REJECTED`、`TASK_COMPLETED`、`ITEM_COMPLETED`、`PROJECT_LEADER_TRANSFERRED` |
| **`SHARED_TO`** | **同权责内部协同**（如发给组织管理员的待审单据，同事间需知晓还有谁收到了通知） | 同事件每 25 人合并为 1 条 `INBOX_GROUP_EMAIL (4)` | 并列放入 `To: 管理员A, 管理员B...`（互相可见） | 携带公共 `kind + sourceId` → 前端调 `PUT /app/notifications/read-by-source` | `JOIN_APPLICATION`（入组申请）、`DELETION_REQUEST`（删除申请） |
| **`SHARED_BCC`** | **大范围广播通知**（如全组织公告，人数多且不宜向全员暴露彼此邮箱） | 同事件每 25 人合并为 1 条 `INBOX_GROUP_EMAIL (4)` | `To: undisclosed-recipients:;`，真实收件人放入信封 `BCC` 且剥离 `Bcc` 头（互相不可见） | 携带公共 `kind + sourceId` → 前端调 `PUT /app/notifications/read-by-source` | 预留开箱即用，新广播通知直接声明即可 |

### 3. 三个关键设计问答（Why it works this way）

#### Q1：为什么群发要在「写入 Outbox 时」按 25 人预分片，而不是只写 1 条大记录在发信时切分？
**答：为了保证部分失败重试时的幂等性，防止前一批收件人重复收信。**
假设一个大组织有 45 名收件人，单封邮件上限 25 人（分第 1 片 25 人、第 2 片 20 人）。如果只存 1 条 Outbox 记录，一旦第 1 片发送成功、第 2 片因网络抖动失败，下次 Outbox 重试整条记录会导致**第 1 片的 25 人再次收到重复邮件**。
在入队阶段就按 `longlian.mail.max-recipients-per-mail`（默认 `25`）切分为多条独立的 `INBOX_GROUP_EMAIL`（每片以该片首条 `user_notification.id` 作为唯一 `dedupe_key`），**每条 Outbox 记录严格对应最多 1 次 SMTP 发信操作**，片与片之间成功/重试完全隔离。

#### Q2：群发候选人里有人关了个人邮件开关，甚至关到只剩 1 个人怎么办？
**答：`InboxGroupEmailOutboxHandler` 在发信前做动态过滤与智能单人降级：**
- **全部候选人均关闭开关或未绑邮箱（剩 0 人）** → 直接跳过（`SKIPPED`），连业务来源表都不查，省掉无效 SQL。
- **过滤后恰好只剩 1 人开启通知** → 自动降级为单人 `To` 邮件，并把链接从公共 `kind + sourceId` 切换回该用户专属的 `notificationId` 单发链接。
- **过滤后仍有 ≥ 2 人开启通知** → 仅查询 **1 次** 业务来源生成正文，合封发出 **1 封** 邮件。

#### Q3：群发邮件所有人收到的是同一个链接，点击后怎么只消掉点击者自己的站内未读红点？
**答：通过「公共来源坐标 + 当前登录会话」定位个人未读记录。**
群发链接格式为 `/go?orgId={orgId}&kind={KIND}&sourceId={sourceId}&target={encodedTarget}`。收件人点击链接进入前端 `/go` 页并完成登录与组织切换后，前端调用幂等接口 `PUT /app/notifications/read-by-source`，后端按 `(session.orgId, session.userId, kind, sourceId)` 将**当前登录用户自己**在该来源下的未读通知标为已读，不影响其他管理员的未读状态；重复点击或已提前在站内已读时幂等返回成功，绝不报错阻断跳转。

---

## 三、总体架构与端到端交互时序

```text
业务层 (@Transactional)
  ├─ 协作通知 ──► InboxNotificationService.createBatch()
  │                 ├─ 1. 过滤触发者本人 (recipientUserId != actorUserId)
  │                 ├─ 2. 逐人写入 user_notification (每人独立站内未读记录)
  │                 └─ 3. InboxEmailOutboxWriter 查询 Spec.emailGroupingPolicy()
  │                         ├─ INDIVIDUAL 或组内仅 1 人 ──► 写 outbox_message (INBOX_EMAIL)
  │                         └─ SHARED_TO / SHARED_BCC ──► 按 25 人预分片写 outbox_message (INBOX_GROUP_EMAIL)
  │
  └─ 系统通知 ──► ApplicationEventPublisher.publishEvent(事务内事件)
                    └─ 同步 @EventListener ──► 写 outbox_message (独立系统类型，如 GROUP_APPLICATION_APPROVED_EMAIL)
                                                        │
                                                        ▼ (事务提交后，OutboxDispatchTask 每 15s 调度)
                                              OutboxDispatcher (虚拟线程并发认领)
                                                ├─ INBOX_EMAIL ────────► InboxEmailOutboxHandler
                                                ├─ INBOX_GROUP_EMAIL ──► InboxGroupEmailOutboxHandler (批量查偏好 + 单次查来源)
                                                └─ 系统邮件类型 ────────► 对应系统邮件 OutboxHandler (无开关强制投递)
                                                                              │
                                                                              ▼
                                                                    SmtpMailClient + SmtpSessionPool
                                                                      (Semaphore 并发限流 + 热 Transport 复用 + 坏邮箱剔除自愈)
```

### 整体交互时序图

```mermaid
sequenceDiagram
    autonumber
    actor Actor as 业务触发方
    participant Biz as "业务 Service / UseCase"
    participant Inbox as "InboxNotificationService & Writer"
    participant Registry as "CollaborationNotificationRegistry"
    participant DB as "MariaDB (user_notification / outbox_message)"
    participant Dispatch as "OutboxDispatcher & GroupHandler"
    participant Mail as "SmtpMailClient & SmtpSessionPool"
    actor Admin as 收件人 / 前端 (/go)

    rect rgb(240, 249, 255)
        Note over Actor,DB: 1. 同事务写入站内信与按策略分流 Outbox（以删除申请通知 3 名管理员为例）
        Actor->>Biz: 提交企划/项目删除申请
        Biz->>Inbox: createBatch(orgId, actorUserId, 3 条 DELETION_REQUEST)
        Inbox->>DB: INSERT 3 条 user_notification (每人独立未读)
        Inbox->>Registry: emailGroupingPolicy(DELETION_REQUEST) -> SHARED_TO
        Inbox->>DB: 合并写入 1 条 outbox_message (type=INBOX_GROUP_EMAIL, 含 3 人 userId+notificationId)
    end

    rect rgb(254, 249, 239)
        Note over DB,Mail: 2. 事务外异步合封投递与热 SMTP 连接复用
        Dispatch->>DB: 抢占到期消息 (PROCESSING)
        Dispatch->>DB: UserService.getEmailNotificationRecipients(3 个 userId) 一次批量查偏好
        Dispatch->>Dispatch: 四层开关与有效邮箱过滤（0 人->SKIPPED；剩 1 人->降级单发；>=2 人->合封）
        Dispatch->>Registry: resolve(orgId, sourceId)（仅查询 1 次业务来源）
        Dispatch->>Mail: MailMessage.ofTo(保留开启开关的管理员邮箱列表)
        Mail->>Mail: 借用或新建热 SMTP Transport（局部坏邮箱自动剔除重发）
        Dispatch->>DB: 更新状态为 SENT（闲置 10s 后热连接自动关闭）
    end

    rect rgb(240, 253, 244)
        Note over Admin,DB: 3. 点击邮件外链跳转与按来源自动消红点
        Admin->>Admin: 点击邮件 /go?orgId=1&kind=DELETION_REQUEST&sourceId=56&target=...
        Admin->>Biz: 校验/切换当前组织后 PUT /app/notifications/read-by-source
        Biz->>DB: UPDATE user_notification SET read_at=now WHERE org_id=1 AND recipient=当前管理员 AND kind=5 AND source_id=56
        Admin->>Admin: 刷新站内未读红点并跳转 /dashboard/org-admin/deletion-requests
    end
```

---

## 四、核心类职责与架构门禁

```mermaid
classDiagram
    class CollaborationNotificationSpec {
        <<interface>>
        +kind() InboxNotificationKind
        +label() String
        +preferenceHint() String
        +resolve(orgId, sourceIds) Map~Long, NotificationResolvedSourceBO~
        +emailGroupingPolicy() EmailGroupingPolicy
    }

    class EmailGroupingPolicy {
        <<enumeration>>
        INDIVIDUAL
        SHARED_TO
        SHARED_BCC
    }

    class CollaborationNotificationRegistry {
        +listKinds() List~CollaborationNotificationKindMetaBO~
        +emailGroupingPolicy(kind) EmailGroupingPolicy
        +resolve(orgId, refs) Map~Long, NotificationResolvedSourceBO~
    }

    class InboxEmailOutboxWriter {
        +enqueue(orgId, notifications)
    }

    class InboxEmailOutboxHandler {
        +type() OutboxMessageType
        +deliver(message, executeTime)
    }

    class InboxGroupEmailOutboxHandler {
        +type() OutboxMessageType
        +deliver(message, executeTime)
    }

    class SmtpMailClient {
        +send(MailMessage)
    }

    class SmtpSessionPool {
        ~send(MimeMessage, Address[])
        ~evictExpired()
        +destroy()
    }

    CollaborationNotificationSpec --> EmailGroupingPolicy
    CollaborationNotificationRegistry o-- CollaborationNotificationSpec : 启动校验全枚举覆盖
    InboxEmailOutboxWriter --> CollaborationNotificationRegistry : 查询群发策略并预分片
    InboxEmailOutboxHandler --> SmtpMailClient
    InboxGroupEmailOutboxHandler --> SmtpMailClient
    SmtpMailClient --> SmtpSessionPool
```

### 架构守护规则（由 `ArchitectureRulesTest` 与 `ExternalIoInLoopRulesTest` 强制守门）

1. **三层单向依赖**：`usecase/notification` → `service/user` → `infra/mail` & `infra/outbox`。`service/` 层禁止新增反向依赖 `usecase/`，`infra/mail` 保持零业务依赖。
2. **严禁事务内同步发信**：同步 `@EventListener` 运行在业务数据库事务内，严禁依赖 `..app.infra.mail..` 直接发信；必须同事务写 `outbox_message`，由 `OutboxDispatcher` 在事务外投递。
3. **严禁业务循环逐条发信**：`SmtpMailClient#send` 已纳入 `ExternalIoInLoopRulesTest` 监控，禁止在业务循环中逐人调用发信；多人发信必须走 `MailMessage` 多收件人或 Outbox 群发机制。
4. **枚举全覆盖启动自检**：`CollaborationNotificationRegistry` 启动时校验每个 `InboxNotificationKind` 均有唯一 `Spec`；`OutboxDispatcher` 启动时校验每个 `OutboxMessageType` 均有唯一 `OutboxHandler`，漏配直接 fail-fast。
5. **自触发统一过滤**：`InboxNotificationService.createBatch()` 自动剔除 `recipientUserId == actorUserId` 的记录，操作人自己触发的动作不会给自己发站内信或邮件。

---

## 五、Outbox 状态流转与四层个人开关

### 1. Outbox 投递状态机与群发分流决策

```mermaid
stateDiagram-v2
    [*] --> PENDING : 同事务 enqueueAll() (群发按 25 人预分片)
    PENDING --> PROCESSING : OutboxDispatchTask 抢占 10 分钟租约
    PROCESSING --> SENT : SmtpMailClient.send() 投递成功 (含剔除局部坏邮箱后成功)
    PROCESSING --> SKIPPED : OutboxSkipException (全员关开关 / 无邮箱 / 全坏邮箱 / 来源已删除)
    PROCESSING --> FAILED : OutboxPermanentException (Payload JSON 损坏)
    PROCESSING --> PENDING : 网络抖动 / SMTP 4xx 限流按退避策略重试 (1m→5m→15m→60m)
    PROCESSING --> FAILED : 累计尝试 5 次仍失败
```

### 2. 四层串联邮件开关（`InboxEmailRecipientFilter`）

协作通知（含单发 `INBOX_EMAIL` 与群发 `INBOX_GROUP_EMAIL` 中的每一位候选收件人）统一复用 `user.config` JSON 列按以下顺序校验，任一层显式为 `false` 即跳过该收件人（缺省视为开启，fail-open）：

1. 全局邮件总开关：`emailNotificationsEnabled`
2. 全局该通知类型开关：`notificationKinds.<KIND>`
3. 组织级邮件总开关：`organizationNotifications.<orgId>.emailNotificationsEnabled`
4. 组织级该通知类型开关：`organizationNotifications.<orgId>.notificationKinds.<KIND>`

---

## 六、SMTP 传输层：热连接复用、并发控制与坏邮箱自愈

所有邮件（单发协作邮件、群发协作邮件、系统强制邮件、验证码邮件）统一收口至 `infra/mail/SmtpMailClient`，由包内 `SmtpSessionPool` 管理底层 SMTP 会话（配置前缀 `longlian.mail.*`，均提供开箱即用的默认值）：

| 配置项 | 默认值 | 作用说明 |
| --- | --- | --- |
| `longlian.mail.max-connections` | `2` | 全局最大并发 SMTP 连接数（公平 `Semaphore` 限流，防止 20 个虚拟线程同时握手触发企业邮 `421` 拒绝） |
| `longlian.mail.acquire-timeout-ms` | `15000` | 等待可用连接槽位的超时时间（毫秒） |
| `longlian.mail.idle-timeout-ms` | `10000` | 波次结束后连接闲置自动关闭时间（默认 10 秒无新邮件即断开，**平时保持 0 常驻连接**） |
| `longlian.mail.max-messages-per-connection` | `30` | 单条热连接连续发信上限，达到后自动断开轮换新连接 |
| `longlian.mail.max-connection-lifetime-ms` | `60000` | 单条热连接最大存活时间，超时自动轮换 |
| `longlian.mail.max-recipients-per-mail` | `25` | 单封邮件 `To + CC + BCC` 收件人上限，同时作为群发 Outbox 入队预分片大小与客户端兜底分片阈值 |

### 容错自愈与隐私安全保障

1. **远端静默断连重连**：借用空闲队列中的热 `Transport` 发送时，若企业邮服务端已提前断开空闲连接，会话池自动销毁旧连接、新建连接重发 1 次，上层无感。
2. **群发坏邮箱自动剔除**：
   - 本地组装 MIME 前预检邮箱语法，剔除格式损坏的地址；
   - SMTP 投递捕获 `SendFailedException` 时，若包含局部 `invalidAddresses` 且仍有 `validUnsentAddresses`，自动剔除无效地址并在当前热连接上立即对剩余有效收件人重发，避免「1 个失效邮箱连累整组管理员收不到通知」；若全部收件人均无效则抛 `InvalidMailRecipientException`。
3. **纯 `BCC` 零泄露**：纯密送邮件在邮件头写入标准空组 `To: undisclosed-recipients:;`，向 SMTP 信封仅传递真实收件人，并在写出 MIME 前物理清空 `Bcc` 头。
4. **`last_error` 严格脱敏**：遵守 `db/schema.sql` 约束，`MailDeliveryException` 与 `InvalidMailRecipientException` 的错误文本仅保留异常类名、3 位 SMTP 数字响应码与无效地址计数（如 `发送邮件失败: MessagingException (smtpCode=451)`），**绝不携带任何邮箱地址明文或邮件正文**。

---

## 七、前端消费契约与 `/go` 外链协议

协作通知采用 **Server-Driven UI** 设计，后端作为通知类型与文案的唯一事实来源：

1. **动态类型目录**：`GET /app/notifications/collaboration-kinds` 返回全部类型的 `kind`、`label`、`hint`，前端设置页动态渲染开关，不硬编码枚举。
2. **通用站内列表**：`GET /app/notifications` 统一返回服务端渲染好的 `label`、`message`、`targetPath`、`thumbnailUrl`、`avatarFallback`。
3. **双路 `/go` 邮件外链与自动已读协议**：
   - **单发邮件**：`/go?orgId={orgId}&notificationId={notificationId}&target={encodedTarget}`
     - 前端切换至 `orgId` 后调用 `PUT /app/notifications/{notificationId}/read`。
   - **群发邮件**：`/go?orgId={orgId}&kind={KIND}&sourceId={sourceId}&target={encodedTarget}`
     - 前端按通用标识符规则（`/^[A-Z][A-Z0-9_]*$/` + 正整数 `sourceId`，同样不硬编码枚举名）解析后调用幂等接口 `PUT /app/notifications/read-by-source`（请求体 `{ "kind": "...", "sourceId": "..." }`）。
   - 两条已读路径在失败时均静默放行，不阻断目标页面跳转；未登录时保留完整 `/go?...` 参数跳往登录页，登录成功后自动恢复。

---

## 八、开发者扩展指南（Step-by-Step Cookbook）

### 场景 1：新增一种「1 对 1 个人协作通知」

1. 在 `InboxNotificationKind` 新增枚举项（同步更新 `db/schema.sql` 中 `user_notification.kind` 的注释）。
2. 在 `usecase/notification/spec/` 新增 `CollaborationNotificationSpec` 实现类并标注 `@Component`（无需覆写 `emailGroupingPolicy()`，默认即为 `INDIVIDUAL` 单发）。
3. 在业务编排点调用 `inboxNotificationService.createBatch(...)`。
4. 补充 Spec 解析与投递测试——前端设置页、站内通知面板与 `/go` 跳转自动生效，**前端零改动**。

### 场景 2：新增一种「多人协同审核」或「全组织广播」群发协作通知

与场景 1 完全相同，**唯一区别仅需在你的 `Spec` 实现类中多覆写 1 个方法**：

```java
@Component
@RequiredArgsConstructor
public class MyAnnouncementNotificationSpec implements CollaborationNotificationSpec {
    // ... kind(), label(), preferenceHint(), resolve() 与普通通知完全一致

    @Override
    public EmailGroupingPolicy emailGroupingPolicy() {
        // 同权责管理员公开协调用 SHARED_TO；全员广播隐藏彼此邮箱用 SHARED_BCC
        return EmailGroupingPolicy.SHARED_BCC;
    }
}
```

接入后自动获得：站内信每人独立未读、Outbox 每 25 人预分片幂等入队、四层个人开关批量过滤、剩 1 人自动降级单发、坏邮箱剔除自愈、SMTP 热连接复用，以及点击群发邮件按 `kind + sourceId` 自动标已读——**核心框架与前端均零代码修改**。

### 场景 3：新增一种「多收件人或带抄送（`To + CC`）的系统强制通知」

系统通知不进站内列表、不受个人协作开关控制：

1. 在 `OutboxMessageType` 新增枚举值（同步更新 `db/schema.sql` 中 `outbox_message.type` 注释及 `OutboxDispatcherTest`）。
2. 业务 `service/` 在事务内通过 `ApplicationEventPublisher` 发布领域事件，由 `usecase/notification` 下的同步 `@EventListener` 写入 `outbox_message`。
3. 在对应的 `OutboxHandler` 中组装 HTML（动态文本必须经 `HtmlUtils.htmlEscape(...)` 转义，页脚标识为「系统通知」），直接构造 `MailMessage` 调用 `SmtpMailClient`：

```java
// 示例：主送组织所有者 To，同时抄送平台相关负责人 CC
smtpMailClient.send(new MailMessage(
        fromEmail,
        displayName,
        ownerEmails,   // To 列表
        ccAdminEmails, // CC 列表（无抄送传 List.of()）
        List.of(),     // BCC 列表
        subject,
        htmlContent
));
```

底层的大小写去重、超 25 人自动分片、坏邮箱剔除重发、异常脱敏与 SMTP 热连接复用全部自动生效。
