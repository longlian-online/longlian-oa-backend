# 组织管理端 RBAC 技术设计

本文件说明 `longlian-oa` 组织管理端 RBAC（基于角色的访问控制）的权限模型、数据表结构、鉴权链路、接口契约、存量迁移方案以及与前端的协作边界。

---

## 一、设计目标与边界

### 设计目标

1. **轻量直观**：不引入权限继承、拒绝策略（Deny）或数据级规则，只解决汉化组内「不同管理职责分给不同成员」的核心诉求。
2. **权限可配置**：权限定义存储在数据库并由系统管理端（`/admin`）维护，不写死在代码枚举字典中；第一版按**组织管理端页面**粒度划分（每页一个权限码），并额外提供一个跨企划代管权限。
3. **支持多角色**：单个组织成员可同时绑定多个组织角色，最终权限取所有绑定角色的并集。
4. **所有者兜底**：每个组织唯一一名 `ORG_OWNER`（组织所有者）的既有语义不变——默认拥有全部已启用权限、不可被停用、不可修改角色，且**独占**组织角色管理与成员角色分配能力，避免提权风险。

### 明确不做

- 不做系统管理端（`/admin/**`）自身的 RBAC，系统管理员仍沿用 `admin.role`。
- 不做页面内按钮级/读写分离细分（第一版按页面一刀切；后续如需细化，只需在系统管理端新增权限码并调整对应接口注解）。
- 不做数据级权限（如“仅管理某几个企划”继续走企划负责人机制）。
- 不改变 OpenAPI（`/open/v1/**`）的权限边界：密钥始终只拥有普通成员权限，不因持有者绑定组织角色而放大。

---

## 二、权限模型与初始权限清单

### 模型总览

```text
[系统管理端 /admin]
  org_permission (全局权限目录，支持增改/启停)
        ▲
        │ (N:M) org_role_permission
        │
[组织管理端 /orgadmin — 仅 ORG_OWNER 可维护]
  org_role (按 org_id 隔离的组织自定义角色)
        ▲
        │ (N:M) org_member_role
        │
  organization_member (org_role 收敛为 ORG_OWNER / ORG_USER)
```

- **权限解析规则**：
  - `ORG_OWNER`：不查角色关联表，直接拥有 `org_permission` 中全部 `status = ENABLED` 的权限码。
  - `ORG_USER`：查 `org_member_role` → `org_role`（未删除）→ `org_role_permission` → `org_permission`（`status = ENABLED` 且未删除），取权限码并集。
  - 已停用的 `org_permission` 在解析时自动过滤，既不可被新勾选，也不再对已有角色生效（具备平台级紧急开关能力）。

### 第一版初始权限清单（共 14 项）

第一版对应前端 `AppSidebar` 中的全部 13 个组织管理端页面，加上 1 个跨企划代管权限，通过数据迁移脚本初始化入库：

| 分组（`group_name`） | 权限码（`code`） | 权限名称（`name`） | 对应前端页面 / 后端作用域 |
| --- | --- | --- | --- |
| 内容与配置 | `org:projects` | 企划管理 | `/dashboard/org-admin/projects` · `ProjectController` |
| 内容与配置 | `org:files` | 文件管理 | `/dashboard/org-admin/files` · `OrgFileController`（含个人设置中的存储设置入口） |
| 内容与配置 | `org:project-types` | 企划类型管理 | `/dashboard/org-admin/project-types` · `ProjectTypeController` |
| 内容与配置 | `org:preset-tags` | 预制标签管理 | `/dashboard/org-admin/preset-tags` · `OrganizationPresetTagController` |
| 内容与配置 | `org:preset-fields` | 表单字段管理 | `/dashboard/org-admin/preset-fields` · `OrganizationPresetFieldController` |
| 成员与审核 | `org:members` | 成员管理 | `/dashboard/org-admin/members` · `OrganizationMemberController`（成员列表、统计、已接取任务、启停） |
| 成员与审核 | `org:invites` | 邀请码管理 | `/dashboard/org-admin/invites` · `OrganizationMemberController`（邀请码查询、生成、吊销） |
| 成员与审核 | `org:applications` | 入组申请审核 | `/dashboard/org-admin/applications` · `OrganizationMemberController`（入组申请列表、审核） |
| 成员与审核 | `org:deletion-requests` | 删除请求审核 | `/dashboard/org-admin/deletion-requests` · `DeletionRequestController` |
| 流程与组织 | `org:tasks` | 原子任务管理 | `/dashboard/org-admin/tasks` · `BaseTaskController` |
| 流程与组织 | `org:workflows` | 工作流模板管理 | `/dashboard/org-admin/workflows`（含 `/create`）· `TaskTemplateController` |
| 流程与组织 | `org:webhooks` | Webhook 管理 | `/dashboard/org-admin/webhooks` · `OrgWebhookController` |
| 流程与组织 | `org:settings` | 组织设置 | `/dashboard/org-admin/settings` · `OrgAdminOrganizationController` |
| 企划协作 | `org:planning-override` | 企划代管 | 用户端跨企划管理能力 · `PlanningAccessPolicy`（非负责人打回、分配、代提交、取消接取、标记完成、转移负责人等） |

> **所有者独占能力（不进入 `org_permission` 表）**：组织角色管理（`/dashboard/org-admin/roles`）与成员角色分配（`PUT /orgadmin/members/{memberId}/roles`）固定由 `@RequireOrgOwner` 控制，不可下放。

---

## 三、数据库设计（MariaDB 10.11 / Atlas）

### 对既有冻结表的决策

`db/schema.sql` 中历史冻结的 4 张全局 RBAC 表（`role`、`permission`、`role_permission`、`user_role`）缺少多租户 `org_id` 隔离，且包含无用的菜单树字段（`perm_type`、`parent_id`、`path`）。本次**不复用**这 4 张表，新建语义清晰、无历史包袱的 `org_*` 4 张表；历史冻结表保持不动，后续在单独清理 PR 中移除。

### 新增表结构

所有表变更遵循 `db/schema.sql` 唯一真实来源规范，主键使用雪花 ID（`bigint NOT NULL`），时间字段与字符集与现有表一致：

```sql
-- 1. 全局组织权限定义表（由系统管理端维护）
CREATE TABLE `org_permission` (
  `id` bigint NOT NULL COMMENT "权限ID",
  `code` varchar(64) NOT NULL COMMENT "权限编码（如：org:projects），创建后不可修改",
  `name` varchar(50) NOT NULL COMMENT "权限名称",
  `group_name` varchar(32) NOT NULL COMMENT "分组名称（用于管理端分组展示）",
  `description` varchar(200) NULL COMMENT "权限说明",
  `sort_order` int NOT NULL DEFAULT 0 COMMENT "展示排序，值越小越靠前",
  `status` tinyint NOT NULL DEFAULT 1 COMMENT "状态 1-启用 0-停用",
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted_at` datetime NULL COMMENT "软删除时间",
  PRIMARY KEY (`id`),
  UNIQUE INDEX `uk_org_permission_code` (`code`),
  INDEX `idx_org_permission_status_sort` (`status`, `sort_order`, `id`)
) CHARSET utf8mb4 COLLATE utf8mb4_unicode_520_ci COMMENT "组织管理端权限定义表";

-- 2. 组织自定义角色表（按组织隔离）
CREATE TABLE `org_role` (
  `id` bigint NOT NULL COMMENT "角色ID",
  `org_id` bigint NOT NULL COMMENT "所属组织ID",
  `name` varchar(32) NOT NULL COMMENT "角色名称",
  `description` varchar(200) NULL COMMENT "角色说明",
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted_at` datetime NULL COMMENT "软删除时间",
  PRIMARY KEY (`id`),
  INDEX `idx_org_role_org` (`org_id`, `deleted_at`)
) CHARSET utf8mb4 COLLATE utf8mb4_unicode_520_ci COMMENT "组织自定义角色表";

-- 3. 组织角色-权限关联表（硬删除同步，不软删）
CREATE TABLE `org_role_permission` (
  `id` bigint NOT NULL COMMENT "主键ID",
  `org_id` bigint NOT NULL COMMENT "所属组织ID（冗余，便于按组织隔离查询与防跨组织越权）",
  `role_id` bigint NOT NULL COMMENT "组织角色ID",
  `permission_id` bigint NOT NULL COMMENT "权限ID",
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE INDEX `uk_org_role_perm` (`role_id`, `permission_id`),
  INDEX `idx_org_role_perm_org_perm` (`org_id`, `permission_id`)
) CHARSET utf8mb4 COLLATE utf8mb4_unicode_520_ci COMMENT "组织角色权限关联表";

-- 4. 组织成员-角色关联表（多角色，硬删除同步，不软删）
CREATE TABLE `org_member_role` (
  `id` bigint NOT NULL COMMENT "主键ID",
  `org_id` bigint NOT NULL COMMENT "所属组织ID",
  `member_id` bigint NOT NULL COMMENT "组织成员ID（organization_member.id）",
  `role_id` bigint NOT NULL COMMENT "组织角色ID",
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE INDEX `uk_org_member_role` (`member_id`, `role_id`),
  INDEX `idx_org_member_role_org_role` (`org_id`, `role_id`)
) CHARSET utf8mb4 COLLATE utf8mb4_unicode_520_ci COMMENT "组织成员角色关联表";
```

> **设计说明**：
> - `org_role_permission` 与 `org_member_role` 使用独立关联表而非 JSON 列，是为了让「按权限码反查有权限的成员」（如审核通知路由）和「按权限统计引用角色数」都能直接走索引 JOIN，避免 `JSON_CONTAINS` 全表扫描。
> - 两张关联表采用覆盖写（先删后插或差量增删）并硬删除，避免软删除导致的唯一索引冲突。
> - `org_role.name` 在同一组织内未删除记录中保持唯一（由业务层加分布式锁或查重保证，避免软删除后同名角色无法重建）。

---

## 四、后端鉴权与业务改造

### 1. 请求鉴权链路（纯 Java 注解 + 现有拦截器，不走 Spring Security 方法级授权）

Spring Security 仅保留现有的**登录认证层**（JWT、`/admin/**` 系统管理员、`/open/**` OpenAPI 密钥）。组织内授权全部收口到纯 Java 注解与现有的 `OrganizationScopeInterceptor`（Spring MVC `HandlerInterceptor`），不再依赖 `@PreAuthorize`、SpEL 或往 `SecurityContextHolder` 覆写组织角色 `GrantedAuthority`：

#### 自定义注解（`common/annotation/`）

```java
/**
 * 声明访问该接口所需的组织权限码。
 * 可标注在 Controller 类或方法上，方法级注解覆盖类级注解；
 * 配置多个权限码时采用 OR 语义（满足任一已启用权限即放行）。
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequireOrgPermission {
    String[] value();
}

/**
 * 声明该接口仅限当前组织的 ORG_OWNER（组织所有者）访问。
 * 可标注在 Controller 类或方法上，方法级注解覆盖类级注解。
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequireOrgOwner {
}
```

#### 拦截器执行流程

```text
HTTP Request (Authorization + X-Org-Id)
   │
   ▼
JwtAuthenticationFilter (校验用户登录态)
   │
   ▼
OrganizationScopeInterceptor
   ├─ 校验 @UserSession(REQUIRED)、X-Org-Id、organization 与 organization_member 均启用
   ├─ 写入 OrganizationScope(orgId, memberId, orgRole)
   └─ 解析当前 HandlerMethod 的鉴权注解（方法优先于类；同一接口禁止同时标注两个注解）
        ├─ 无鉴权注解（普通成员接口）
        │    └─ 直接放行，零额外 RBAC 查询
        ├─ @RequireOrgOwner
        │    └─ 校验 member.orgRole == ORG_OWNER，否则返回无权限 Result
        └─ @RequireOrgPermission({"org:xxx", ...})
             └─ 调用 OrgRbacService.hasAnyPermission(orgId, member, codes)
                  ├─ ORG_OWNER ──► 校验 codes 中是否存在 status = ENABLED 的权限
                  └─ ORG_USER  ──► 校验成员绑定角色是否具备 codes 中任一已启用权限
                  └─ 不通过返回与现有 AccessDeniedHandler 一致的无权限 Result
```

- **不写死字典，如何与注解配合**：
  - Controller 上只声明所需权限码字符串（如 `@RequireOrgPermission("org:projects")`），权限码的合法性校验、名称、分组、启停状态全部以数据库 `org_permission` 为唯一真实来源。
  - 若某权限码在系统管理端被停用，`hasAnyPermission` 校验直接返回 `false`，对应接口立即对所有成员（包括 `ORG_OWNER`）关闭访问，实现统一的平台级开关语义。
  - 若某接口同时需要 `@RequireOrgPermission` / `@RequireOrgOwner`，但未声明 `@UserSession(REQUIRED)`，拦截器直接拒绝并报错，避免配置疏漏。

### 2. Controller 注解替换映射

- 将 11 个 `controller/orgadmin/` 下的 `@PreAuthorize("hasRole('ORG_ADMIN')")` 按第二章表格逐一替换为对应的 `@RequireOrgPermission("org:xxx")`；原 `@PreAuthorize("hasRole('ORG_OWNER')")` 替换为 `@RequireOrgOwner`。
- `OrganizationMemberController` 按方法拆分鉴权：
  - 成员查询/统计/已接取任务/启停：`@RequireOrgPermission("org:members")`
  - 邀请码列表/生成/吊销：`@RequireOrgPermission("org:invites")`
  - 入组申请列表/审核：`@RequireOrgPermission("org:applications")`
  - 成员角色分配（新接口）：`@RequireOrgOwner`
- **跨页面只读依赖核查**：
  - 工作流模板编辑器（`org:workflows`）若拉取启用中的原子任务列表走成员侧 `/app/task/base`，则无额外权限依赖；若调用 `/orgadmin/task/base/list`，需将该方法声明为 `@RequireOrgPermission({"org:tasks", "org:workflows"})`。实现时以实际前端调用路径为准。
- **防漏配架构测试**：
  - 在单元测试中扫描 `controller/orgadmin/**` 下所有带映射注解的端点方法，强制断言每个方法（或其所在类）必须同时具备 `@UserSession(REQUIRED)` 以及 `@RequireOrgPermission` 或 `@RequireOrgOwner`（且二者不冲突），从测试期杜绝新增管理端接口遗漏鉴权。

### 3. 业务侧 3 处耦合点同步改造

| 现有位置 | 原逻辑 | 改造后逻辑 |
| --- | --- | --- |
| `PlanningAccessPolicy.isOrgManager()` | 调用 `isEnabledAdministrator` 判断 `ORG_OWNER / ORG_ADMIN` | 判断是否拥有 `org:planning-override`（`ORG_OWNER` 自动具备） |
| `AdminReviewNotificationPublisher` | 给所有 `ORG_OWNER / ORG_ADMIN` 发入组/删除审核通知 | 按权限精准投递：`JOIN_APPLICATION` 发给 `ORG_OWNER` + 持有 `org:applications` 的启用成员；`DELETION_REQUEST` 发给 `ORG_OWNER` + 持有 `org:deletion-requests` 的启用成员 |
| `MemberStatusHandler` | 禁止停用 `ORG_OWNER` 与 `ORG_ADMIN` | `ORG_OWNER` 可停用任意非 Owner 成员；非 Owner 的 `org:members` 持有者**只能停用未绑定任何角色的普通成员**，禁止停用 Owner、自己以及任何绑定了管理角色的成员，防止管理员互踢 |

### 4. 分层与包归属（遵循 `docs/structure.md`）

- `controller/admin/AdminOrgPermissionController`：系统管理端权限定义 CRUD。
- `controller/orgadmin/OrgRoleController`：组织角色 CRUD 与可选权限查询。
- `service/rbac/`：
  - `OrgPermissionService`：全局权限目录维护与启用权限查询。
  - `OrgRoleService`：组织角色 CRUD、角色权限绑定、新建组织默认角色初始化。
  - `OrgRbacService`：成员有效权限解析、按权限码反查启用成员 ID（供通知投递使用）、成员角色绑定覆盖写。
- 严格遵循 Mapper 规范：所有查询与条件更新封装在 `OrgPermissionMapper`、`OrgRoleMapper`、`OrgRolePermissionMapper`、`OrgMemberRoleMapper` 的 `default` 方法或同名 XML 中，Service 不直接构造 `LambdaQueryWrapper`。

### 5. 缓存策略（第一版保持简单）

- 组织规模以汉化组为主（单组织成员与角色数量很少），第一版可直接查库（4 表均走主键/联合索引，单次请求开销极低），避免分布式缓存失效边界复杂度。
- 预留 `OrgRbacService` 统一入口；后续如压测发现拦截器查询成为瓶颈，再在 `OrgRbacService` 内部增加按 `orgId` 维度版本号的 Redis 缓存，无需改动上游调用方。

---

## 五、接口契约概览

所有接口遵守 RESTful 风格、`PageRequestDTO` / `PageResultVO`、`@JsonLongIdString` 与 `ResultResponseBodyAdvice` 自动包装约定。

### 1. 系统管理端：权限目录维护（`/admin/org-permissions`）

仅系统管理员（`SYSTEM_ADMIN`）可访问：

| 方法与路径 | 说明 | 关键入参 / 约束 |
| --- | --- | --- |
| `GET /admin/org-permissions` | 查询权限列表（按 `sort_order, id` 升序，支持 `keyword`、`groupName`、`status` 筛选） | 返回含 `usedRoleCount`（被引用角色数） |
| `POST /admin/org-permissions` | 新增权限定义 | `code`（正则 `^[a-z][a-z0-9:_-]{1,63}$`，全局唯一）、`name`、`groupName`、`description`、`sortOrder` |
| `PUT /admin/org-permissions/{id}` | 编辑权限元数据 | 允许改 `name`、`groupName`、`description`、`sortOrder`；**不允许修改 `code`** |
| `PATCH /admin/org-permissions/{id}/status` | 启用 / 停用权限 | `status`（`ENABLED` / `DISABLED`） |
| `DELETE /admin/org-permissions/{id}` | 软删除权限 | 仅允许删除**未被任何未删除组织角色引用**的权限；已被引用时拒绝并提示改用停用 |

### 2. 组织管理端：角色与授权（`/orgadmin/roles`、`/orgadmin/members`）

以下接口均要求 `@UserSession(REQUIRED)` + `@RequireOrgOwner`：

| 方法与路径 | 说明 | 关键入参 / 约束 |
| --- | --- | --- |
| `GET /orgadmin/roles/permissions` | 获取当前可勾选的已启用权限列表 | 按 `groupName`、`sortOrder` 排序，只返回 `status = ENABLED` 的权限 |
| `GET /orgadmin/roles` | 获取本组织角色列表 | 返回角色基本信息、已绑定权限列表、已分配成员数 `memberCount` |
| `POST /orgadmin/roles` | 创建组织角色 | `name`（1–32 字，组织内唯一）、`description`（选填，最多 200 字）、`permissionIds`（允许为空或有效启用权限 ID 集合） |
| `PUT /orgadmin/roles/{roleId}` | 编辑组织角色 | 同创建；覆盖更新角色绑定的权限集合 |
| `DELETE /orgadmin/roles/{roleId}` | 删除组织角色 | 软删除 `org_role`，同事务硬删除对应的 `org_role_permission` 与 `org_member_role`（前端删除前展示受影响成员数并二次确认） |
| `PUT /orgadmin/members/{memberId}/roles` | 设置成员的组织角色（多选覆盖） | `roleIds: List<Long>`（允许空数组表示清空全部管理角色）；目标不能是 `ORG_OWNER`，所有 `roleId` 必须属于当前组织且未删除 |

> 原 `PATCH /orgadmin/members/{memberId}/role` 在前端完成切换后下线（过渡期可返回明确升级提示或同步下线，视前后端发版节奏而定）。

### 3. 用户端组织信息扩展

- 所属组织接口（`OrgSimpleInfoVO`）与成员列表接口（`OrgMemberInfoVO`）：
  - `OrgSimpleInfoVO` 新增 `permissions: List<String>`（当前用户在对应组织的有效权限码集合；`ORG_OWNER` 由后端直接返回全部已启用权限码）。
  - `OrgMemberInfoVO` 新增 `roles: List<OrgRoleBriefVO>`（`id`、`name`），用于成员列表展示多角色标签；`orgRole` 保留 `ORG_OWNER` / `ORG_USER` 以标识所有者身份。

---

## 六、存量数据迁移与新组织初始化

通过 `db/data-migrations/` 编写幂等迁移脚本，保证现有组织平滑过渡、权限零丢失：

1. **初始化权限目录**：按第二章清单幂等插入 14 条 `org_permission`（以 `code` 判重）。
2. **创建默认角色**：为每个尚未拥有默认角色的存量组织，创建角色「组织管理员」（`description = "默认组织管理员角色，拥有全部组织管理权限"`），并绑定上述 14 条权限。
3. **迁移既有管理员**：将 `organization_member` 中所有 `org_role = 'ORG_ADMIN'` 的记录写入 `org_member_role` 绑定本组织的「组织管理员」角色，随后将其 `org_role` 更新为 `ORG_USER`。
4. **新建组织默认初始化**：用户通过建组邀请码创建新组织（`UserOnboardingHandler`）时，自动创建默认角色「组织管理员」（绑定当前所有已启用权限），避免新组织每次都需从零创建通用管理员角色。

---

## 七、前端协作契约摘要

- **侧栏「管理」主入口**：判断 `currentOrg.permissions.length > 0`（或 `isOwner`）即展示，不再判断 `ORG_ADMIN`。
- **管理端二级导航**：每项声明对应 `permission` 码，按 `permissions.includes(code)` 过滤；「角色管理」菜单项仅 `orgRole === 'ORG_OWNER'` 可见。
- **管理端默认跳转**：`/dashboard/org-admin` 不再写死重定向到 `/dashboard/org-admin/projects`，改为跳转到当前用户第一个有权限的管理端页面；无任何权限时回到 `/dashboard/planning`。
- **个人设置「存储设置」**：展示条件由「组织所有者或组织管理员」改为拥有 `org:files` 权限。
- **前端仅做展示和预校验，所有授权以服务端为准**。

---

## 八、测试覆盖要求

落地实现时需同步补齐单元测试与 API 测试：

- **单元测试**：`OrgPermissionService`（编码唯一/不可修改/引用保护）、`OrgRoleService`（同组织重名/跨组织角色越权防护/删除清理关联）、`OrgRbacService`（多角色权限并集、停用权限过滤、Owner 兜底）、`MemberStatusHandler`（防互踢规则）、`AdminReviewNotificationPublisher`（按权限码定向通知）。
- **API 测试**：`/admin/org-permissions` 权限 CRUD、`/orgadmin/roles` 仅 Owner 可访问与跨组织隔离、`PUT /orgadmin/members/{memberId}/roles` 多角色赋值、各 `orgadmin` Controller 在缺少对应权限码时返回无权限拒绝、具备对应权限码时正常放行、OpenAPI 密钥不放大管理权限。
