# 通知与邮件投递技术设计

本文件说明后端通知体系的分类边界、事务内 Outbox 投递架构、分层解耦规范以及新增通知类型的扩展方式。

---

## 一、通知分类与核心边界

系统将异步通知分为两类，在渠道、开关策略与视觉标识上严格隔离：

| 维度 | 协作通知（`InboxNotification`） | 系统通知（`SystemEmail` / 强制邮件） |
| --- | --- | --- |
| **定位** | 日常业务协作提醒（任务流、待审单据等） | 平台/账号/成员资格等关键状态必达通知 |
| **站内通知** | 写入 `user_notification` 表，在站内通知列表展示 | 不写入 `user_notification`，不进站内列表 |
| **个人设置开关** | 受 `user.config` 的 `emailNotificationsEnabled` 与 `notificationKinds` 控制 | **无开关，强制发送**（即使关闭全局邮件开关仍投递） |
| **Outbox 类型** | `OutboxMessageType.INBOX_EMAIL` | 独立业务枚举（如 `OutboxMessageType.GROUP_APPLICATION_APPROVED_EMAIL`） |
| **邮件页脚标识** | 「协作通知」 | 「系统通知」 |
| **典型场景** | `TASK_READY`、`TASK_ASSIGNED`、`TASK_REJECTED`、`ITEM_COMPLETED`、`JOIN_APPLICATION`、`DELETION_REQUEST` | 入组申请通过邮件（`GROUP_APPLICATION_APPROVED_EMAIL`） |

> 验证码邮件（登录、注册、找回密码）属于同步/即时的交互验证链路，由 `EmailNotificationService` 与 `EmailVerifyCodeAsyncSender` 直接发送，不走 `outbox_message`。

---

## 二、总体架构与分层约束

所有异步邮件投递均复用 `outbox_message` 事务发件箱与 `OutboxDispatcher`（`ScheduledTaskEngine` + 虚拟线程并发执行），保证业务写库与发信任务的强一致性。

```text
业务 Service (@Transactional)
   ├─ 协作通知 ──► InboxNotificationService.createBatch()
   │                  ├─ 写入 user_notification
   │                  └─ InboxEmailOutboxWriter ──► 写入 outbox_message (type = INBOX_EMAIL)
   │
   └─ 系统通知 ──► ApplicationEventPublisher.publishEvent(事件)
                      └─ 同步 @EventListener (usecase/notification)
                           └─ OutboxService.enqueueAll() ──► 写入 outbox_message (独立 type)
                                                                       │
                                                                       ▼ (事务提交后由 OutboxDispatchTask 调度)
                                                             OutboxDispatcher
                                                               ├─ INBOX_EMAIL ──► InboxEmailOutboxHandler (校验个人开关)
                                                               └─ 独立系统类型 ──► 对应 OutboxHandler (强制发送)
```

### 架构守护规则（由 `ArchitectureRulesTest` 强制校验）

1. **单向依赖**：`service/` 层禁止反向依赖 `usecase/`。需要触发系统通知的 `service/` 应通过 Spring `ApplicationEventPublisher` 发布事务内事件，由 `usecase/notification` 中的监听器订阅并落库 Outbox。
2. **严禁同步发信**：同步 `@EventListener` 运行在发布方数据库事务内，严禁直接调用 `MailUtil` 或其他远程 IO 客户端；必须先写入 `outbox_message`，由 `OutboxDispatcher` 在事务外异步投递。

---

## 三、Outbox 投递与异常处理约定

`OutboxHandler.deliver(OutboxMessage, LocalDateTime)` 需遵循统一异常语义：

| 异常类型 | 语义 | Outbox 状态流转 | 适用场景 |
| --- | --- | --- | --- |
| 正常返回 | 投递成功 | `SENT (3)` | `MailUtil.send(...)` 成功 |
| `OutboxSkipException` | 业务前置条件不满足，跳过且不再重试 | `SKIPPED (5)` | 协作通知被用户开关关闭；收件人/组织不可用或未绑定邮箱；来源记录已删除 |
| `OutboxPermanentException` | 载荷损坏，不可恢复 | `FAILED (4)` | Payload JSON 解析失败或缺失必填字段 |
| 其他 `RuntimeException` | 瞬时故障（如 SMTP 网络抖动） | 按 `OutboxRetryPolicy` 退避重试 | 邮件服务器超时或连接失败 |

### 幂等去重

- `outbox_message` 建有唯一索引 `uk_outbox_message_dedupe (type, dedupe_key)`。
- **协作通知**：以 `user_notification.id` 作为 `dedupeKey`。
- **系统通知**：以业务单据主键（如 `applicationId`）或唯一业务键作为 `dedupeKey`，防止重复审批或并发触发导致重复发信。

---

## 四、邮件模板与安全规范

1. **公共模板加载**：模板加载、`${inboxNotificationPixel}` 像素注入与 `${link}` / `${displayName}` 校验统一复用包内工具 `InboxEmailTemplateSupport`。
2. **HTML 转义**：所有动态文本（组织名、企划/项目名、显示名 `longlian.display-name`、跳转链接 `href`）在拼装 HTML 前**必须**经过 `HtmlUtils.htmlEscape(...)`。
3. **模板存放**：HTML 模板统一放在 `app/src/main/resources/templates/`，并在单元测试中覆盖模板渲染、HTML 转义、开关策略（或强制跳过开关）及各类异常分支。

---

## 五、扩展指南：如何新增一类通知

- **新增协作通知**（需进站内列表且可被用户关闭，详见 [协作通知基础架构重构落地计划](collaboration-notification-refactor-plan.md)）：
  1. 在 `InboxNotificationKind` 增加枚举值（同步更新 `db/schema.sql` 中 `user_notification.kind` 的注释）。
  2. 新增 `CollaborationNotificationSpec` 实现类并注册为 Spring Bean，集中声明 `kind`、`label`、`preferenceHint` 及来源解析出的 `message`、`targetPath`、`imageResourceIds` / `avatarFallback`（`CollaborationNotificationRegistry` 启动时校验枚举全覆盖）。
  3. 在业务编排层（`usecase/` 或通过事务内事件解耦的监听侧，禁止 `service/` 直接新增对 `usecase/` 的依赖）调用 `InboxNotificationService.createBatch(...)` 写入站内通知并自动入队 `INBOX_EMAIL`。
  4. 补充 Spec 来源解析、邮件投递及 API 集成测试；前端通过 `GET /app/notifications/collaboration-kinds`、通用 `NotificationVO` 与 `/go?target=...` 自动适配，无需手动修改前端代码。
- **新增系统通知**（无需站内列表、强制发送邮件）：
  1. 在 `OutboxMessageType` 增加独立枚举值（或规划统一系统邮件类型）。
  2. 在业务 `service/` 事务成功节点发布领域/应用事件（不依赖 `usecase`）。
  3. 在 `usecase/notification` 新增 `@EventListener`（写 `outbox_message`）、`OutboxHandler`（不检查用户通知开关）与页脚标为「系统通知」的 HTML 模板。
  4. 更新 `OutboxDispatcherTest` 的处理器集合（`OutboxDispatcher` 启动会校验所有 `OutboxMessageType` 均已注册对应 `OutboxHandler`）并补齐单元与 API 落库测试。
