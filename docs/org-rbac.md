# 组织管理端 RBAC 技术文档

本文件说明 `longlian-oa` 组织管理端多角色 RBAC（基于角色的访问控制）的权限模型、鉴权链路、数据存储、核心类职责、业务联动规则、接口契约以及扩展指南。

---

## 一、权限模型与边界

组织内授权由**静态权限枚举**、**组织自定义角色**与**成员多角色绑定**三层组成，严格按 `org_id` 进行多租户隔离：

| 层级 | 定义 / 维护入口 | 作用域 | 说明 |
| --- | --- | --- | --- |
| **组织权限枚举（`OrgPermission`）** | 后端代码 `common/enumeration/OrgPermission.java` | 全局（编译期固定） | 定义全部可分配权限码、名称、分组与说明，与接口注解引用同一枚举常量，消除前后端与数据库的双处维护 |
| **组织自定义角色（`org_role`）** | 组织管理端 `/orgadmin/roles` | 单组织（`org_id`） | 仅当前组织的 `ORG_OWNER` 可维护，每个角色可勾选任意数量的权限码 |
| **成员多角色绑定（`org_member_role`）** | 组织管理端 `PUT /orgadmin/members/{memberId}/roles` | 单组织成员 | 仅 `ORG_OWNER` 可调整；单个成员可同时绑定多个角色，最终有效权限取并集 |

### 角色与权限解析规则

- **`ORG_OWNER`（组织所有者）**：每个组织唯一一名，不可修改角色、不可被停用。鉴权与权限查询不查 `org_member_role`，默认拥有 `OrgPermission` 中的全部权限，并**独占**组织角色管理与成员角色分配能力。
- **`ORG_USER`（普通成员）**：管理端权限完全由 `org_member_role` → `org_role`（未删除）→ `org_role_permission.permission_code` 的并集决定，并过滤掉不在当前 `OrgPermission` 枚举中的历史编码。历史 `ORG_ADMIN` 基础角色值及兼容接口 `PATCH /orgadmin/members/{memberId}/role` 已彻底移除。
- **OpenAPI 边界**：`/open/v1/**` 仅按普通成员身份执行；`RequestAccessContext.isOpenApi()` 在权限链路全局禁用组织管理权限与 `PLANNING_OVERRIDE` 代管权，不依赖调用点手动关闭。
- **系统管理端边界**：`/admin/**` 通过 `@RequireAdminRole(PUBLIC | ANY_ADMIN | ROOT_ONLY)` 与 `AdminRoleInterceptor` 统一鉴权，不再使用 `@PreAuthorize`，由 `ArchitectureRulesTest` 强制守门。
- **资源动作能力下发**：任务实例列表接口（`GET /app/task/instance/item/{itemId}`）由 `TaskCapabilityEvaluator` 按当前用户、管理权与流程状态统一计算并下发 `capabilities`（`canClaim`、`canSubmit`、`canSaveDraft`、`canAbandon`、`canReset`、`canReject`、`canCancelClaim`、`canAssign`、`canProxySubmit`），前端不再维护第二套状态机权限逻辑。

---

## 二、总体架构与鉴权时序

Spring Security 仅负责登录认证层（JWT、`/admin/**`、`/open/**`）。组织内鉴权通过纯 Java 注解 `@RequireOrgPermission`、`@RequireOrgOwner` 与 Spring MVC 拦截器 `OrganizationScopeInterceptor` 完成，不依赖 `@PreAuthorize`、SpEL 或覆写 `SecurityContextHolder`。

### 自定义鉴权注解（`common/annotation/`）

- **`@RequireOrgPermission(OrgPermission[] value)`**：标注在 Controller 类或方法上，方法级注解覆盖类级注解。声明多个枚举项时采用 **OR** 语义（持有任一权限即放行）。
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
    else @RequireOrgPermission(permissions)
        Scope->>RbacSvc: hasAnyPermission(orgId, member, permissions)
        alt ORG_OWNER
            RbacSvc-->>Scope: 直接放行
        else ORG_USER
            RbacSvc-->>Scope: 校验成员绑定角色是否包含任一目标权限码
        end
        RbacSvc-->>Scope: true 放行 / false 返回 ResultCode.UNAUTHORIZED_OPERATION (3)
    end
```

---

## 三、数据表与核心类说明

### 数据表结构（`db/schema.sql`）

| 表名 | 职责 | 关键索引 / 删除语义 |
| --- | --- | --- |
| `org_role` | 按组织隔离的自定义角色 | `idx_org_role_org (org_id, deleted_at)`；软删除（`deleted_at`），同组织未删除名称唯一 |
| `org_role_permission` | 角色与权限码的多对多关联（`permission_code VARCHAR(64)`） | `uk_org_role_perm (role_id, permission_code)`、`idx_org_role_perm_org_code (org_id, permission_code)`；硬删除同步 |
| `org_member_role` | 成员与角色的多对多关联 | `uk_org_member_role (member_id, role_id)`、`idx_org_member_role_org_role (org_id, role_id)`；硬删除同步 |

> 历史冻结的 `role`、`permission`、`role_permission`、`user_role` 表及对应死代码已彻底移除（生产环境通过 `db/operations/drop_legacy_rbac_tables.sql` 清理，存量 `ORG_ADMIN` 通过 `db/data-migrations/org_admin_role_cleanup.sql` 归并为 `ORG_USER`）。

### 核心类与职责

| 模块 | 类 | 职责 |
| --- | --- | --- |
| 权限枚举 | `common/enumeration/OrgPermission` | 维护全部 16 项组织管理权限编码、名称、分组与说明 |
| 注解与拦截 | `common/annotation/RequireOrgPermission`<br>`common/annotation/RequireOrgOwner`<br>`common/annotation/RequireAdminRole`<br>`common/interceptor/OrganizationScopeInterceptor`<br>`common/interceptor/AdminRoleInterceptor`<br>`common/security/OrganizationScope`<br>`common/security/RequestAccessContext` | 声明组织端与平台管理端接口权限并在进入 Controller 前统一校验；`OrganizationScope` 在单请求内懒加载缓存有效权限，`RequestAccessContext` 识别 `AccessMode.OPEN_API` 防止越权代管 |
| 任务能力评估 | `service/workflow/task/TaskCapabilityEvaluator` | 统一计算任务实例的 9 项操作能力并随 `ItemTaskInstanceVO.capabilities` 下发 |
| 组织角色 | `controller/orgadmin/OrgRoleController`<br>`service/rbac/OrgRoleService`<br>`mapper/OrgRoleMapper`<br>`mapper/OrgRolePermissionMapper` | 组织所有者查询权限目录、维护自定义角色与权限绑定、建组默认角色初始化 |
| 权限解析与授权 | `service/rbac/OrgRbacService`<br>`mapper/OrgMemberRoleMapper` | 解析成员有效权限（优先复用请求级 `OrganizationScope` 缓存）、校验单/多权限、按权限反查启用成员、覆盖写成员角色绑定 |
| 架构守门 | `arch/ArchitectureRulesTest` | 校验 `controller/orgadmin/**` 必须声明 `@RequireOrgPermission` 或 `@RequireOrgOwner`，`controller/admin/**` 必须声明 `@RequireAdminRole`，禁止 `@PreAuthorize`；校验 `controller/open/**` 不混用 `@UserSession` 或组织/平台管理注解 |

---

## 四、内置权限目录与业务联动

`OrgPermission` 枚举内置 16 个权限码（15 个组织管理端页面 + 1 个跨企划代管权限）；存量环境通过 `db/data-migrations/org_rbac_backfill.sql` 与后续权限补绑迁移脚本为既有组织默认角色「组织管理员」绑定内置权限并将存量 `ORG_ADMIN` 成员迁移至 `org_member_role`：

| 分组 | 枚举常量 | 权限编码 | 名称 | 对应接口 / 业务作用域 |
| --- | --- | --- | --- | --- |
| 内容与配置 | `PROJECTS` | `org:projects` | 企划管理 | `orgadmin/ProjectController`（`/orgadmin/projects/**`） |
| 内容与配置 | `FILES` | `org:files` | 文件管理 | `orgadmin/OrgFileController`（`/orgadmin/files/**`），并控制个人设置中的本地存储目录入口 |
| 内容与配置 | `PROJECT_TYPES` | `org:project-types` | 企划类型管理 | `orgadmin/ProjectTypeController`（`/orgadmin/project-types/**`） |
| 内容与配置 | `PRESET_TAGS` | `org:preset-tags` | 预制标签管理 | `orgadmin/OrganizationPresetTagController`（`/orgadmin/preset-tags/**`） |
| 内容与配置 | `PRESET_FIELDS` | `org:preset-fields` | 表单字段管理 | `orgadmin/OrganizationPresetFieldController`（`/orgadmin/preset-fields/**`） |
| 内容与配置 | `SITES` | `org:sites` | 站点导航管理 | `orgadmin/OrganizationSiteController`（`/orgadmin/sites/**`） |
| 成员与审核 | `MEMBERS` | `org:members` | 成员管理 | `orgadmin/OrganizationMemberController`（成员列表、提交统计、已接取任务、启停） |
| 成员与审核 | `OVERVIEW` | `org:overview` | 协作概况 | `orgadmin/OrgOverviewController`（`/orgadmin/overview/**`），并放行查看成员已接取任务 |
| 成员与审核 | `INVITES` | `org:invites` | 邀请码管理 | `orgadmin/OrganizationMemberController`（邀请码查询、生成、吊销） |
| 成员与审核 | `APPLICATIONS` | `org:applications` | 入组申请审核 | `orgadmin/OrganizationMemberController`（入组申请列表、审核） |
| 成员与审核 | `DELETION_REQUESTS` | `org:deletion-requests` | 删除请求审核 | `orgadmin/DeletionRequestController`（`/orgadmin/deletion-requests/**`） |
| 流程与组织 | `TASKS` | `org:tasks` | 原子任务管理 | `orgadmin/BaseTaskController`（`/orgadmin/task/base/**`；其中 `/list` 同时放行 `WORKFLOWS` 供工作流编辑器拉取原子任务） |
| 流程与组织 | `WORKFLOWS` | `org:workflows` | 工作流模板管理 | `orgadmin/TaskTemplateController`（`/orgadmin/task/template/**`） |
| 流程与组织 | `WEBHOOKS` | `org:webhooks` | Webhook 管理 | `orgadmin/OrgWebhookController`（`/orgadmin/webhooks/**`） |
| 流程与组织 | `SETTINGS` | `org:settings` | 组织设置 | `orgadmin/OrgAdminOrganizationController`（`/orgadmin/organizations/**`） |
| 企划协作 | `PLANNING_OVERRIDE` | `org:planning-override` | 企划代管 | `PlanningAccessPolicy`（非企划负责人执行打回、分配、代提交、取消接取、标记完成、转移负责人等） |

### 业务侧联动规则

1. **企划协作代管（`PlanningAccessPolicy`）**：非企划负责人的管理权判断统一调用 `orgRbacService.hasPermission(orgId, userId, OrgPermission.PLANNING_OVERRIDE)`。
2. **审核通知定向投递（`AdminReviewNotificationPublisher`）**：
   - `JOIN_APPLICATION`（入组申请）仅投递给本组织启用中的 `ORG_OWNER` 与持有 `OrgPermission.APPLICATIONS` 的启用成员。
   - `DELETION_REQUEST`（删除申请）仅投递给本组织启用中的 `ORG_OWNER` 与持有 `OrgPermission.DELETION_REQUESTS` 的启用成员。
3. **成员停用防护（`MemberStatusHandler` / `OrganizationMemberService`）**：
   - 停用前在组织锁内重新校验操作者仍具备 `OrgPermission.MEMBERS` 权限。
   - 禁止停用 `ORG_OWNER`、禁止停用自己、禁止停用仍绑定任意组织自定义角色的成员（需先由所有者移除其管理角色后再停用）。
4. **新建组织默认角色（`UserOnboardingHandler`）**：通过建组邀请码创建新组织时，自动调用 `OrgRoleService.initializeDefaultAdminRole(orgId)` 创建「组织管理员」默认角色并绑定 `OrgPermission` 中的全部权限码。

---

## 五、接口契约

### 1. 组织管理端：`/orgadmin/roles` 与成员授权（均要求 `@RequireOrgOwner`）

| 方法与路径 | 说明 | 约束 |
| --- | --- | --- |
| `GET /orgadmin/roles/permissions` | 查询当前可分配的全部权限列表 | 直接返回 `OrgPermission` 枚举定义顺序（`code`、`name`、`groupName`、`description`） |
| `GET /orgadmin/roles` | 查询本组织角色列表 | 返回绑定权限列表与 `memberCount` |
| `POST /orgadmin/roles` | 创建组织角色 | `name` 1–32 字且组织内唯一；`permissionCodes` 必须均属于 `OrgPermission` 枚举 |
| `PUT /orgadmin/roles/{roleId}` | 编辑组织角色并覆盖权限绑定 | 仅限当前组织角色 |
| `DELETE /orgadmin/roles/{roleId}` | 删除组织角色 | 同事务硬删除关联的 `org_role_permission` 与 `org_member_role` 并软删 `org_role` |
| `PUT /orgadmin/members/{memberId}/roles` | 覆盖设置成员的组织角色列表 | 禁止修改 `ORG_OWNER`；`roleIds` 必须均属于当前组织，传空数组表示清空全部自定义角色 |

### 2. 用户端与成员列表扩展字段

- **`GET /app/user/organizations`（`OrgSimpleInfoVO`）**：返回 `permissions: List<String>`（当前用户在各组织的有效权限码集合；`ORG_OWNER` 返回 `OrgPermission` 全部权限码）。前端据此控制顶栏「管理」入口、侧栏二级导航、默认跳转页与个人设置中的存储设置入口。
- **`POST /orgadmin/members`（`OrgMemberInfoVO`）**：返回 `roles: List<OrgRoleBriefVO>`（`id`、`name`），用于成员列表展示多角色标签与初始化角色分配弹窗。

---

## 六、扩展指南：新增受 RBAC 保护的组织管理端能力

新增一个需要独立权限控制的组织管理端页面或接口时，按以下 4 步完成接入：

1. **新增枚举项**：在 `common/enumeration/OrgPermission.java` 中追加枚举常量（编码、名称、分组与说明）。
2. **标注后端接口**：在对应 `controller/orgadmin/` 类或方法上标注 `@RequireOrgPermission(OrgPermission.YOUR_CODE)`，并确保方法参数或类声明了 `@UserSession(OrganizationDeclaration.REQUIRED)`。
3. **配置前端入口**：在前端 `src/lib/permissions.ts` 追加权限码常量，并在 `src/lib/routeAccess.ts` 为新路由声明对应权限要求，侧栏菜单、Layout 级细粒度守卫、Route Loader 与 `/dashboard/org-admin` 默认跳转会自动生效。
4. **运行守门测试**：执行 `./mvnw test -pl app -Dtest=ArchitectureRulesTest`，确认新端点已通过组织管理端鉴权注解完整性检查。
