# 协作通知基础架构重构落地计划

本计划在合并 [PR #358（企划负责人转移协作通知）](https://github.com/longlian-online/longlian-oa-backend/pull/358) 后执行，目标是建立「**后端注册驱动、前端零改动**」的**协作通知**基础设施。

> **范围限定**：本方案仅针对可配置、进站内列表的**协作通知**（`CollaborationNotification`），不改变不可配置、强制发送的**系统通知**链路。

---

## 一、现状与改造目标

### 现状痛点
每新增一种协作通知（如 `PROJECT_LEADER_TRANSFERRED`），需同时修改：
- **后端**：枚举、`NotificationSourceResolver`、`InboxEmailCopy`、`InboxEmailLink`、`NotificationVO`。
- **前端（每次必改 4 处并同步发版）**：`NotificationVO` 联合类型、`notificationPresentation` 文案与路径、`externalEntry.ts` 路由参数解析、`NotificationPreferences.tsx` 开关列表。

### 改造目标
- **后端**：新增协作通知只需增加 1 个枚举值 + 1 个 `CollaborationNotificationSpec` 实现类。
- **前端**：一次性改造后，后续新增协作通知**无需任何代码改动与发版**，自动支持站内列表展示、邮件 `/go` 跳转、以及个人设置页开关配置。

---

## 二、后端改造方案（`longlian-oa-backend`）

### 1. 策略接口与注册表
在 `app/src/main/java/online/longlian/app/usecase/notification/` 下建立：
- **`CollaborationNotificationSpec` 接口**：
  - `InboxNotificationKind kind()`：所属协作通知类型。
  - `String label()`：中文名称（如 `"负责人转移"`、`"可以开始"`）。
  - `String preferenceHint()`：个人设置页开关说明文案。
  - `Map<Long, CollaborationNotificationView> resolve(Long orgId, List<Long> sourceIds)`：批量解析来源并返回统一渲染结果：
    - `String message`（站内信与邮件共用同一套文案）
    - `String targetPath`（站内相对路径，必须以 `/dashboard/` 开头）
    - `List<Long> imageResourceIds`（缩略图资源 ID）
    - `String avatarFallback`（无缩略图时的首字兜底，如入组申请申请人首字）
- **`CollaborationNotificationRegistry`**：
  - 注入所有 `CollaborationNotificationSpec` Bean，按 `InboxNotificationKind` 建索引。
  - 启动时校验所有 `InboxNotificationKind` 枚举值均已注册，缺失或重复则 fail-fast。
  - 统一输出 `List<CollaborationNotificationKindVO>` 供接口返回。

### 2. 迁移现有 7 种协作通知为独立 Spec
| 枚举 | Spec 类（建议） | 跳转 `targetPath` |
| --- | --- | --- |
| `TASK_READY` | `TaskReadyNotificationSpec` | `/dashboard/planning/{projectId}/items/{itemId}?taskInstanceId={taskInstanceId}` |
| `TASK_ASSIGNED` | `TaskAssignedNotificationSpec` | `/dashboard/planning/{projectId}/items/{itemId}?taskInstanceId={taskInstanceId}` |
| `TASK_REJECTED` | `TaskRejectedNotificationSpec` | `/dashboard/planning/{projectId}/items/{itemId}?taskInstanceId={taskInstanceId}` |
| `ITEM_COMPLETED` | `ItemCompletedNotificationSpec` | `/dashboard/planning/{projectId}/items/{itemId}` |
| `JOIN_APPLICATION` | `JoinApplicationNotificationSpec` | `/dashboard/org-admin/applications` |
| `DELETION_REQUEST` | `DeletionRequestNotificationSpec` | `/dashboard/org-admin/deletion-requests` |
| `PROJECT_LEADER_TRANSFERRED` | `ProjectLeaderTransferredNotificationSpec` | `/dashboard/planning/{projectId}` |

迁移完成后，删除 `InboxEmailCopy` 与 `NotificationSourceResolver` 中的类型 `switch`。

### 3. 新增协作通知类型目录接口
- 在 `NotificationController` 新增：
  - `GET /app/notifications/collaboration-kinds`
  - `@Operation(summary = "获取可配置的协作通知类型目录")`
  - 返回 `List<CollaborationNotificationKindVO>`（字段：`kind`、`label`、`hint`）。

### 4. `NotificationVO` 通用化
- 在 `NotificationVO` 补充通用展示字段：
  - `label`（String）
  - `message`（String，来源不可用时返回 `"通知关联内容已不可访问"`）
  - `targetPath`（String，可空，来源不可用时为 `null`）
  - `avatarFallback`（String，可空）
- 保留 `id`、`kind`、`sourceId`、`createdAt`、`readAt`、`thumbnailUrl`（过渡期可保留 `source` 兼容，待前端全量切换后再清理）。

### 5. 邮件 `/go` 外链收口
- `InboxEmailLink` 统一生成：
  `/go?orgId={orgId}&notificationId={notificationId}&target={urlEncodedTargetPath}`
- `InboxEmailOutboxHandler` 直接消费 `CollaborationNotificationRegistry` 解析出的 `message` 与 `targetPath`，不再维护独立的邮件文案和路由拼装分支。

---

## 三、前端改造方案（`longlian-oa-frontend`）

### 1. 动态渲染协作通知开关
- 在 `src/api/notifications.ts` 新增 `getCollaborationNotificationKinds()`，请求 `GET /app/notifications/collaboration-kinds`。
- 在 `src/components/settings/NotificationPreferences.tsx` 移除硬编码 `KINDS` 常量，改为通过 `useApiQuery` 拉取协作通知类型目录动态渲染开关列表（`config.notificationKinds[item.kind] !== false`）。

### 2. 站内信展示通用化
- `src/types/notifications.ts`：`NotificationVO` 改为通用结构，不再按 `kind` 穷举 `source` 联合类型。
- `src/lib/notification.ts`：`notificationPresentation()` 直接读取 `notification.label`、`notification.message`、`notification.targetPath`；`notificationAvatarMark()` 直接读取 `notification.avatarFallback`，移除对 `JOIN_APPLICATION` 的特判。

### 3. `/go` 外链通用解析与旧邮件兼容
- `src/lib/externalEntry.ts`：
  - 优先解析 `target` 参数，使用既有站内路径校验（必须以 `/dashboard/` 开头，禁止 `\\`、`://`、空白字符）。
  - 若无 `target` 参数，回退到现有旧 `type`（`TASK_READY` 等）解析逻辑，确保历史已发送邮件仍可正常打开。

---

## 四、落地顺序与验收标准

1. **合入前置依赖**：先在 GitHub 合并 `longlian-oa-backend#358` 到 `main`。
2. **后端重构 PR**：完成 `CollaborationNotificationSpec` / `Registry`、`GET /app/notifications/collaboration-kinds`、`NotificationVO` 通用字段、`/go` 通用 `target` 外链，并通过 `./mvnw test` 与 CI `api-test`。
3. **前端适配 PR**：完成动态开关、通用站内信展示、通用 `/go` 解析（含旧链接兼容单测），并通过类型检查与前端单测。
4. **验收标准**：在不修改任何前端代码的情况下，仅在后端新增一个协作通知类型并触发，前端个人设置页能自动出现该开关、站内信能正确展示与跳转、邮件 `/go` 链接能正常打开。
