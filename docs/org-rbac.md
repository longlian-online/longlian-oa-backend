# 组织管理端 RBAC 技术文档

本文件说明 `longlian-oa` 组织管理端多角色 RBAC（基于角色的访问控制）的权限模型、鉴权链路、数据存储、核心类职责、业务联动规则、接口契约以及扩展指南。

---

## 一、权限模型与边界

组织内授权由**平台级权限目录**、**组织自定义角色**与**成员多角色绑定**三层组成，严格按 `org_id` 进行多租户隔离：

| 层级 | 维护入口 | 作用域 | 说明 |
| --- | --- | --- | --- |
| **组织权限目录（`org_permission`）** | 系统管理端 `/admin/org-permissions` | 全局 | 由系统管理员维护权限编码、名称、分组、说明、排序与启停状态；权限编码创建后只读 |
| **组织自定义角色（`org_role`）** | 组织管理端 `/orgadmin/roles` | 单组织（`org_id`） | 仅当前组织的 `ORG_OWNER` 可维护，每个角色可勾选任意数量的已启用权限 |
| **成员多角色绑定（`org_member_role`）** | 组织管理端 `PUT /orgadmin/members/{memberId}/roles` | 单组织成员 | 仅 `ORG_OWNER` 可调整；单个成员可同时绑定多个角色，最终有效权限取并集 |

### 角色与权限解析规则

- **`ORG_OWNER`（组织所有者）**：每个组织唯一一名，不可修改角色、不可被停用。鉴权与权限查询不查 `org_member_role`，默认拥有 `org_permission` 中全部 `status = ENABLED` 的权限，并**独占**组织角色管理与成员角色分配能力。
- **`ORG_USER`（普通成员）**：管理端权限完全由 `org_member_role` → `org_role`（未删除）→ `org_role_permission` → `org_permission`（`status = ENABLED` 且未删除）的并集决定。
- **平台级停用生效**：在系统管理端将某条权限设为 `DISABLED` 后，该权限在角色配置中不可新选，且在运行时对**全部成员（含 `ORG_OWNER`）**立即失效。
- **OpenAPI 边界**：`/open/v1/**` 仅按普通成员身份执行，不加载组织管理角色或权限。
- **系统管理端边界**：`/admin/**` 仍由 `admin.role` 与 Spring Security 控制，不参与组织 RBAC。

---

## 二、总体架构与鉴权时序

Spring Security 仅负责登录认证层（JWT、`/admin/**`、`/open/**`）。组织内鉴权通过纯 Java 注解 `@RequireOrgPermission`、`@RequireOrgOwner` 与 Spring MVC 拦截器 `OrganizationScopeInterceptor` 完成，不依赖 `@PreAuthorize`、SpEL 或覆写 `SecurityContextHolder`。

### 自定义鉴权注解（`common/annotation/`）

- **`@RequireOrgPermission(String[] value)`**：标注在 Controller 类或方法上，方法级注解覆盖类级注解。声明多个权限码时采用 **OR** 语义（持有任一已启用权限即放行）。
- **`@RequireOrgOwner`**：标注在 Controller 类或方法上，方法级注解覆盖类级注解。仅放行当前组织的 `ORG_OWNER`。
- **互斥与前置约束**：同一类或同一方法禁止同时标注 `@RequireOrgOwner` 与 `@RequireOrgPermission`；标注上述任一注解的接口必须同时声明 `@UserSession(OrganizationDeclaration.REQUIRED)`，否则拦截器直接拒绝。

### 请求鉴权时序图

```mermaid
sequenceDiagram
    autonumber
    actor Client as 前端 / 调用方
    participant JWT as "JwtAuthenticationFilter"
    participant Scope as "OrganizationScopeInterceptor"
    participant MemberSvc as "OrganizationMembershipService"
    participant RbacSvc as "OrgRbacService"
    participant Ctrl as "Controller"

    Client->>JWT: HTTP 请求（Authorization + X-Org-Id）
    JWT->>Scope: 校验 JWT 并注入 UserDetailImpl
    Scope->>Scope: 解析 @RequireOrgOwner / @RequireOrgPermission（方法优先于类）
    Scope->>MemberSvc: requireEnabledMember(userId, orgId)
    MemberSvc-->>Scope: OrganizationMember（启用中的组织与成员）
    alt 普通成员接口（无组织鉴权注解）
        Scope->>Ctrl: 写入 OrganizationScope 后直接放行（零 RBAC 查库）
    else @RequireOrgOwner
        Scope->>RbacSvc: isOwner(member)
        RbacSvc-->>Scope: true 放行 / false 返回 ResultCode.UNAUTHORIZED_OPERATION (3)
    else @RequireOrgPermission(codes)
        Scope->>RbacSvc: hasAnyPermission(orgId, member, codes)
        alt ORG_OWNER
            RbacSvc-->>Scope: 校验 org_permission 中是否存在任一 ENABLED 编码
        else ORG_USER
            RbacSvc-->>Scope: 校验成员绑定角色是否包含任一 ENABLED 编码
        end
        RbacSvc-->>Scope: true 放行 / false 返回 ResultCode.UNAUTHORIZED_OPERATION (3)
    end
```

---

## 三、数据表与核心类说明

### 数据表结构（`db/schema.sql`）

| 表名 | 职责 | 关键索引 / 删除语义 |
| --- | --- | --- |
| `org_permission` | 全局组织权限定义目录 | `uk_org_permission_code (code)`、`idx_org_permission_status_sort (status, sort_order, id)`；软删除（`deleted_at`） |
| `org_role` | 按组织隔离的自定义角色 | `idx_org_role_org (org_id, deleted_at)`；软删除（`deleted_at`），同组织未删除名称唯一 |
| `org_role_permission` | 角色与权限多对多关联 | `uk_org_role_perm (role_id, permission_id)`、`idx_org_role_perm_org_perm (org_id, permission_id)`；硬删除同步 |
| `org_member_role` | 成员与角色多对多关联 | `uk_org_member_role (member_id, role_id)`、`idx_org_member_role_org_role (org_id, role_id)`；硬删除同步 |

> 历史遗留的 `role`、`permission`、`role_permission`、`user_role` 表仍保持冻结状态，不参与本套授权链路。

### 核心类与职责

| 模块 | 类 | 职责 |
| --- | --- | --- |
| 注解与拦截 | `common/annotation/RequireOrgPermission`<br>`common/annotation/RequireOrgOwner`<br>`common/interceptor/OrganizationScopeInterceptor` | 声明接口权限要求并在请求进入 Controller 前统一校验 |
| 权限目录 | `controller/admin/AdminOrgPermissionController`<br>`service/rbac/OrgPermissionService`<br>`mapper/OrgPermissionMapper` | 系统管理端维护权限目录（查询、新增、更新元数据、启停、未引用删除） |
| 组织角色 | `controller/orgadmin/OrgRoleController`<br>`service/rbac/OrgRoleService`<br>`mapper/OrgRoleMapper`<br>`mapper/OrgRolePermissionMapper` | 组织所有者维护自定义角色与权限绑定、建组默认角色初始化 |
| 权限解析与授权 | `service/rbac/OrgRbacService`<br>`mapper/OrgMemberRoleMapper` | 解析成员有效权限、校验单/多权限、按权限反查启用成员、覆盖写成员角色绑定 |
| 架构守门 | `arch/ArchitectureRulesTest` | 校验 `controller/orgadmin/**` 下所有端点必须声明 `@RequireOrgPermission` 或 `@RequireOrgOwner`，且禁止出现 `@PreAuthorize` |

---

## 四、内置权限目录与业务联动

系统通过 `db/data-migrations/org_rbac_backfill.sql` 初始化 14 个内置权限码（13 个组织管理端页面 + 1 个跨企划代管权限），并为既有组织初始化默认角色「组织管理员」及迁移存量 `ORG_ADMIN` 成员：

| 分组 | 权限编码 | 名称 | 对应接口 / 业务作用域 |
| --- | --- | --- | --- |
| 内容与配置 | `org:projects` | 企划管理 | `orgadmin/ProjectController`（`/orgadmin/projects/**`） |
| 内容与配置 | `org:files` | 文件管理 | `orgadmin/OrgFileController`（`/orgadmin/files/**`），并控制个人设置中的本地存储目录入口 |
| 内容与配置 | `org:project-types` | 企划类型管理 | `orgadmin/ProjectTypeController`（`/orgadmin/project-types/**`） |
| 内容与配置 | `org:preset-tags` | 预制标签管理 | `orgadmin/OrganizationPresetTagController`（`/orgadmin/preset-tags/**`） |
| 内容与配置 | `org:preset-fields` | 表单字段管理 | `orgadmin/OrganizationPresetFieldController`（`/orgadmin/preset-fields/**`） |
| 成员与审核 | `org:members` | 成员管理 | `orgadmin/OrganizationMemberController`（成员列表、提交统计、已接取任务、启停） |
| 成员与审核 | `org:invites` | 邀请码管理 | `orgadmin/OrganizationMemberController`（邀请码查询、生成、吊销） |
| 成员与审核 | `org:applications` | 入组申请审核 | `orgadmin/OrganizationMemberController`（入组申请列表、审核） |
| 成员与审核 | `org:deletion-requests` | 删除请求审核 | `orgadmin/DeletionRequestController`（`/orgadmin/deletion-requests/**`） |
| 流程与组织 | `org:tasks` | 原子任务管理 | `orgadmin/BaseTaskController`（`/orgadmin/task/base/**`；其中 `/list` 同时放行 `org:workflows` 供工作流编辑器拉取原子任务） |
| 流程与组织 | `org:workflows` | 工作流模板管理 | `orgadmin/TaskTemplateController`（`/orgadmin/task/template/**`） |
| 流程与组织 | `org:webhooks` | Webhook 管理 | `orgadmin/OrgWebhookController`（`/orgadmin/webhooks/**`） |
| 流程与组织 | `org:settings` | 组织设置 | `orgadmin/OrgAdminOrganizationController`（`/orgadmin/organizations/**`） |
| 企划协作 | `org:planning-override` | 企划代管 | `PlanningAccessPolicy`（非企划负责人执行打回、分配、代提交、取消接取、标记完成、转移负责人等） |

### 业务侧联动规则

1. **企划协作代管（`PlanningAccessPolicy`）**：非企划负责人的管理权判断统一调用 `orgRbacService.hasPermission(orgId, userId, "org:planning-override")`。
2. **审核通知定向投递（`AdminReviewNotificationPublisher`）**：
   - `JOIN_APPLICATION`（入组申请）仅投递给本组织启用中的 `ORG_OWNER` 与持有 `org:applications` 的启用成员。
   - `DELETION_REQUEST`（删除申请）仅投递给本组织启用中的 `ORG_OWNER` 与持有 `org:deletion-requests` 的启用成员。
3. **成员停用防护（`MemberStatusHandler` / `OrganizationMemberService`）**：
   - 停用前在组织锁内重新校验操作者仍具备 `org:members` 权限。
   - 禁止停用 `ORG_OWNER`、禁止停用自己、禁止停用仍绑定任意组织自定义角色的成员（需先由所有者移除其管理角色后再停用）。
4. **新建组织默认角色（`UserOnboardingHandler`）**：通过建组邀请码创建新组织时，自动调用 `OrgRoleService.initializeDefaultAdminRole(orgId)` 创建「组织管理员」默认角色并绑定当前全部已启用权限。

---

## 五、接口契约

### 1. 系统管理端：`/admin/org-permissions`

| 方法与路径 | 说明 | 约束 |
| --- | --- | --- |
| `GET /admin/org-permissions`（兼容末尾 `/`） | 查询权限目录（支持 `keyword`、`groupName`、`status` 筛选） | 返回 `List<OrgPermissionVO>`，含 `usedRoleCount` |
| `POST /admin/org-permissions`（兼容末尾 `/`） | 新增权限定义 | `code` 匹配 `^[a-z][a-z0-9:_-]{1,63}$` 且全局唯一 |
| `PUT /admin/org-permissions/{id}` | 编辑权限元数据（名称、分组、说明、排序） | `code` 不可修改 |
| `PATCH /admin/org-permissions/{id}/status` | 启用或停用权限 | 停用后立即对全员（含 `ORG_OWNER`）生效 |
| `DELETE /admin/org-permissions/{id}` | 软删除权限 | 仅允许删除 `usedRoleCount == 0` 的权限；已被引用时拒绝并提示改为停用 |

### 2. 组织管理端：`/orgadmin/roles` 与成员授权（均要求 `@RequireOrgOwner`）

| 方法与路径 | 说明 | 约束 |
| --- | --- | --- |
| `GET /orgadmin/roles/permissions` | 查询当前可分配的已启用权限列表 | 按 `sort_order, id` 升序 |
| `GET /orgadmin/roles` | 查询本组织角色列表 | 返回绑定权限列表与 `memberCount` |
| `POST /orgadmin/roles` | 创建组织角色 | `name` 1–32 字且组织内唯一；`permissionIds` 必须均为已启用权限 |
| `PUT /orgadmin/roles/{roleId}` | 编辑组织角色并覆盖权限绑定 | 仅限当前组织角色 |
| `DELETE /orgadmin/roles/{roleId}` | 删除组织角色 | 同事务硬删除关联的 `org_role_permission` 与 `org_member_role` 并软删 `org_role` |
| `PUT /orgadmin/members/{memberId}/roles` | 覆盖设置成员的组织角色列表 | 禁止修改 `ORG_OWNER`；`roleIds` 必须均属于当前组织，传空数组表示清空全部自定义角色 |

### 3. 用户端与成员列表扩展字段

- **`GET /app/user/organizations`（`OrgSimpleInfoVO`）**：返回 `permissions: List<String>`（当前用户在各组织的有效权限码集合；`ORG_OWNER` 返回全部已启用权限码）。前端据此控制顶栏「管理」入口、侧栏二级导航、默认跳转页与个人设置中的存储设置入口。
- **`POST /orgadmin/members`（`OrgMemberInfoVO`）**：返回 `roles: List<OrgRoleBriefVO>`（`id`、`name`），用于成员列表展示多角色标签与初始化角色分配弹窗。

---

## 六、扩展指南：新增受 RBAC 保护的组织管理端能力

新增一个需要独立权限控制的组织管理端页面或接口时，按以下 4 步完成接入：

1. **录入权限定义**：在系统管理端 `/admin/org-permissions` 新增权限码（或在版本发布的数据迁移脚本中 `INSERT IGNORE INTO org_permission`）。
2. **标注后端接口**：在对应 `controller/orgadmin/` 类或方法上标注 `@RequireOrgPermission("org:your-code")`，并确保方法参数或类声明了 `@UserSession(OrganizationDeclaration.REQUIRED)`。
3. **配置前端入口**：在前端 `src/components/layout/AppSidebar.tsx` 为新菜单项声明 `permission: "org:your-code"`，侧栏显隐与 `/dashboard/org-admin` 默认跳转会自动生效。
4. **运行守门测试**：执行 `./mvnw test -pl app -Dtest=ArchitectureRulesTest`，确认新端点已通过组织管理端鉴权注解完整性检查。
