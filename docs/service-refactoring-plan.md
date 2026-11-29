# 后端代码与 Service 层优化方案

> **适用范围**：`app` 模块（重点为 `service/` 层与 `pojo/bo/`，兼顾 `controller/` 与 `service/` 协作边界）  
> **核心前提**：**零对外接口破坏**（所有 HTTP / OpenAPI 路径、入参 DTO、出参 VO、错误码、事务与并发语义保持 100% 兼容）  
> **当前状态**：架构决策已确认，新规范已同步落入 [`standard.md`](standard.md) 与 [`AGENTS.md`](../AGENTS.md)；所有重构步骤均在本 PR 内按路线图从阶段一（Step-1）起**分步提交**（每步一个独立 commit，每步验证通过）。

---

## 1. 目标与硬性约束

1. **结构更简单清晰**：消除按端别切分导致的业务撕裂、同名类冲突和过深目录层级，让开发者按“业务域”一眼找到代码。
2. **代码更精简、复用率更高**：把散落在 20+ 个 Service 里的权限判定、用户摘要/头像拼装、工作流多表查询、分页转换等横切逻辑收口为统一组件。
3. **拆解巨型大管家 Service**：将 500–950 行的超大 Service 按内聚职责拆分，降低单类认知负担与 Mapper 耦合度。
4. **不破坏契约、小步可回滚**：
   - 不改任何 Controller 路由、DTO/VO 字段、JSON 序列化格式、错误码与数据库表结构（`db/schema.sql` 零变更）。
   - 全程以现有单元测试 + API 集成测试作为回归护栏，在本 PR 内按步骤拆分为独立 commit 推进，随时可按步回退。

---

## 2. 现状体检报告

基于当前 `app/src/main/java/online/longlian/app/` 的静态扫描：
- **全量规模**：`service/` 共 **177 个 Java 文件、18,722 行**（占全模块主力），`controller/` 44 个，`mapper/` 39 个，`pojo/` 521 个。

### 2.1 五大核心病灶

#### 病灶一：按「端别」切分 Service，导致同名碰撞与跨端双向互调
`service/` 按 `app/`、`orgadmin/`、`admin/`、`open/` 切包，但同一业务实体天然跨端：
- **6 组完全同名的类**：
  - `app/project` 与 `orgadmin/project` 各有一套 `ProjectService`、`ProjectServiceImpl`、`ProjectAssembler`、`ProjectQueryBuilder`（其中 `orgadmin` 侧只有 `getAdminProjectList`、`changeProjectStatus` 两个方法）。
  - `app/tasktemplate` 与 `orgadmin/tasktemplate` 各有一套 `TaskTemplateService`、`TaskTemplateServiceImpl`（其中 `app` 侧只有 `listOptions` 一个方法）。
- **跨端双向依赖**：
  - `app → orgadmin`（4 处）：`ItemTaskFlowEditor`、`ProjectWorkshopServiceImpl`、`WorkshopProjectHandler` 依赖 `orgadmin.basetask.BaseTaskService`；`ProjectServiceImpl` 依赖 `orgadmin.projecttype.ProjectTypeCustomFormService`。
  - `orgadmin → app`（2 处）：`OrganizationMemberServiceImpl`、`MemberAssembler` 依赖 `app.mytask.ClaimedTaskLoadService`。
  - `app → open`（1 处）：`UserServiceImpl` 改密时直接调 `open.OpenApiKeyService`。
- **`service/open/` 风格割裂**：其他端都是「域根接口 + `impl/`」，`open/` 却把 22 个文件（含 9 对接口/实现）平铺在同一目录；且部分 Open Service 既调 `app` Service 又绕过它直接注入 4–5 个 Mapper。

#### 病灶二：40+ 个「1:1 空壳接口」+ 机械拆包增加导航噪声
- `service/` 下共 **50 个接口**，真正需要多实现/策略模式的只有 **3 个**：
  - `StorageService`（4 实现：COS / OSS / Local / Null）
  - `OTPStrategyService`（3 实现：邮箱验证 / 建组邀请 / 入组邀请）
  - `NotificationService`（2 实现：Email / Null）
  - （另加回调扩展点 `OutboxHandler`）
- 其余 **40+ 个接口**均为单实现空壳，却被迫维护两份方法签名和一层 `impl/` 目录；而像 `orgadmin/project/` 这种不足 190 行的小域也机械拆成了 4 个文件。

#### 病灶三：5 个巨型「大管家 Service」职责混杂

| 文件 | 行数 | 依赖数 | 混杂的职责 |
|---|---:|---:|---|
| [`OrgFileServiceImpl.java`](../app/src/main/java/online/longlian/app/service/orgadmin/file/impl/OrgFileServiceImpl.java) | 950 | 11（7 Mapper） | 仅 4 个 `public` 方法，内部堆了 **50 个 `private` 方法**；目录树分页、项目/任务双视图、递归展开下载、批量弃置全在一个类里 |
| [`ItemServiceImpl.java`](../app/src/main/java/online/longlian/app/service/app/item/impl/ItemServiceImpl.java) | 629 | 15（**9 Mapper**） | 项目 CRUD/排序/完成/删除审核 + 模板/草稿校验 + 工作流实例与节点生成 |
| [`UserServiceImpl.java`](../app/src/main/java/online/longlian/app/service/app/user/impl/UserServiceImpl.java) | 589 | 14（5 Mapper, 6 Service） | 个人资料/偏好/组织切换 + 密码/邮箱安全与会话清理 + 邀请码建组/入组注册 |
| [`TaskInstanceServiceImpl.java`](../app/src/main/java/online/longlian/app/service/app/taskinstance/impl/TaskInstanceServiceImpl.java) + [`TaskInstanceCommandHandler.java`](../app/src/main/java/online/longlian/app/service/app/taskinstance/impl/TaskInstanceCommandHandler.java) | 500 + 537 | 14 + 7 | 查询/详情组装、草稿暂存、状态机流转（接取/分配/提交/代提交/打回/重置/放弃）、通知与审计 |
| [`ProjectServiceImpl.java`](../app/src/main/java/online/longlian/app/service/app/project/impl/ProjectServiceImpl.java) | 493 | 14（4 Mapper, 6 Service） | 企划 CRUD、成员查询、工坊加入退出、权限与可见性校验 |

#### 病灶四：数据库访问散落 Service 层，跨领域直调 Mapper 泛滥
虽然 [`AGENTS.md`](../AGENTS.md) 约定“Service 不直接使用其他领域的 Mapper”，但当前存在三类数据访问越界问题：
- **24 个 Service 直接注入 ≥ 3 个 Mapper**：`ItemServiceImpl`（9 个）、`OrgFileServiceImpl`（7 个）、`NotificationSourceResolver`（7 个）、`ItemTaskFlowServiceImpl` / `ItemTaskFlowEditor` / `TaskInstanceServiceImpl`（各 6 个）、`OpenTaskQueryServiceImpl`（5 个）、`OpenTaskCommandServiceImpl`（4 个）。
- **Service 层直接拼写查询条件泛滥**：全 `service/` 共出现 **172 次 `new LambdaQueryWrapper`**（分布在 61 个文件），大量存在性检查、软删过滤、节点/提交联查被重复散落在业务编排代码中。
- **残留 `ServiceImpl` / `IService` 继承**：仍有 **6 个实现类**继承 `com.baomidou.mybatisplus.extension.service.impl.ServiceImpl`（`InboxNotificationServiceImpl`、`ProjectWorkshopServiceImpl`、`UserServiceImpl`、`orgadmin/project/ProjectServiceImpl`、`OneTimePasswordServiceImpl`、`OutboxServiceImpl`）及 **3 个接口**继承 `IService`，将持久化通用 CRUD 直接泄漏到业务层。

#### 病灶五：高频横切逻辑分散，复用率低
- **权限与可见性判断分散**：`isPlanningManager` / `managesPlanning` / `checkProjectCreator` / `getCreatorId()` / `OrgRole` 校验散落在 **25 个文件（60+ 处）**。
- **用户摘要 + 头像 URL 拼装重复**：`ResourceService.getResourceReadUrl` 在 **17 个文件出现 47 次**，至少 8 个 Assembler/Service 都在重复写「收 `userId` → 查 `UserMapper` → 调 `ResourceService` 取 `ImageResizePreset.AVATAR` → 兜底昵称」。
- **分页转换样板重复**：手动构造 `Page<>` 与 `PageResultBO` 在 **16 个文件重复 23 次**。

---

## 3. 目标架构与设计约定

### 3.1 分层边界：轻量三层单向依赖（`usecase / service / infra`）

不引入重度 DDD（不写充血实体、不做 Repository 抽象、不包装大量 ValueObject），仅通过**单向依赖分层**把原本混在 `service/` 里的「跨模块聚合编排」「单模块核心实现」「纯技术基础设施」彻底拆清：

```mermaid
flowchart TD
    Ctrl["controller/（HTTP & OpenAPI 入口，按端别，含 OpenAPI VO 裁剪）"]
    UC["usecase/（跨模块编排 + 页面级聚合视图）"]
    Svc["service/（单一业务域核心实现：状态机、规则、不变量）"]
    Inf["infra/（纯技术能力：存储/锁/Outbox/幂等/限流/验证码/邮件/OTP/审计）"]
    Map["mapper/（所有数据库操作）"]

    Ctrl --> UC
    Ctrl -- "简单 CRUD 直达，不造透传" --> Svc
    UC --> Svc
    UC --> Inf
    Svc --> Inf
    Svc --> Map
    UC -. "复杂跨表只读聚合" .-> Map
```

| 层级 | 定位 | 归属内容示例 | 依赖约束 |
|---|---|---|---|
| **`usecase/`** | 跨模块编排、页面聚合视图 | `orgfile/`、`taskplaza/`、`mytask/`、`workshop/`、`deletion/`、`notification/` 及跨模块写编排 | 可编排多个 `service/` 与 `infra/`；**禁止被 `service/` 反向依赖**；不含端别概念 |
| **`service/`** | 单一业务域的核心规则与不变量 | `project/`、`workflow/`、`organization/`、`user/`、`auth/`（含 `OpenApiKeyService`）、`admin/`、`productrelease/` | 只管本领域数据与规则；尽量不跨大域互调；**禁止依赖 `usecase/`** |
| **`infra/`** | 与业务无关的纯技术基础设施 | `storage/`（原 `resource`）、`outbox/`、`idempotency/`、`ratelimit/`、`lock/`、`captcha/`、`mail/`（原 `notify`）、`otp/`、`audit/`、`scheduled/`、`system/` | **零业务依赖**，供上层任意复用 |

> 简单 CRUD（如维护企划类型、修改组织简介）允许 `controller/ → service/` 直达，不强制在 `usecase/` 中增加无意义的透传类；仅在涉及**跨模块编排**或**跨多表聚合视图**时归入 `usecase/`。

### 3.2 六条明确的设计约定（已同步落入 [`standard.md`](standard.md)）

1. **单向依赖三层边界（`usecase / service / infra`）**：`infra/` 零业务依赖；`service/` 只负责单领域核心实现，禁止反向依赖 `usecase/`；跨模块编排与页面级聚合查询（如组织文件树、任务广场、工坊、待办）归入 `usecase/`。跨领域副作用（如改密吊销 OpenAPI 密钥、提交任务触发统计与通知）优先通过 Spring 事务内 `ApplicationEvent` 解耦，避免底层 `service/` 互相耦合。
2. **接口最小化原则**：仅对存在多实现/策略扩展的组件定义接口（`StorageService`、`OTPStrategyService`、`NotificationService`、`OutboxHandler`）；单一实现的业务类直接作为具体类放在域根目录，不再创建 `XxxService` + `impl/XxxServiceImpl` 双份文件。
3. **禁止 `ServiceImpl`，数据库操作全归 Mapper 层**：严禁继承 `com.baomidou.mybatisplus.extension.service.impl.ServiceImpl` 或 `IService`；所有数据库读写（含常规 `LambdaQueryWrapper` / `LambdaUpdateWrapper` 条件构造）必须收敛在 Mapper 层实现（优先使用 Mapper 接口的 `default` 方法，复杂 SQL 按规范使用注解或 XML），业务层只调用语义化的 Mapper 方法，不再直接拼写 Wrapper。
4. **按职责内聚拆分，不按技术后缀机械拆分**：
   - 单类超过 ~300 行或承担多种正交生命周期时，按**业务子职责 / 读写分离（Query / Draft / Command）**拆成独立类。
   - 200 行以内的简单 CRUD 域直接单类搞定，不为形式硬拆 `Assembler`、`QueryBuilder`、`Handler`。
5. **写边界严格，读聚合务实**：
   - **写操作**必须经由该表所属领域的 `service/` 完成，禁止跨领域直接 `insert/update/delete` 别人的 Mapper。
   - **复杂跨表只读聚合**（如 `OrgFile` 目录树、`TaskPlaza` 分组、`NotificationSourceResolver`）归入 `usecase/`，允许直接调用对应 Mapper 的语义化只读方法或共享只读支撑类（如 `UserSummaryResolver`），避免为了层层转发在底层 `service/` 堆砌无业务语义的透传方法。
6. **端别逻辑留在 Controller 层**：`app`、`orgadmin`、`admin`、`open` 的差异本质是**鉴权范围**与**返回字段裁剪**——鉴权留在 Controller `@PreAuthorize` / 过滤器 + `PlanningAccessPolicy`，字段裁剪留在对应 `controller/<端别>/`（含 `controller/open/` 同包的 package-private Assembler），不在 `usecase/` 或 `service/` 中为端别新建透传服务。

---

## 4. 阶段一：抽离高复用底座（低风险、立竿见影）

> 本阶段不搬动现有目录，只新增共享支撑组件并替换散落的重复代码，在本 PR 内按子项分步提交。

### 4.1 统一企划/项目/任务权限策略：`PlanningAccessPolicy`
- **位置**：`service/project/PlanningAccessPolicy`（初期可先放共享包，阶段三归位）
- **收口能力**：
  - `requireVisibleProject(Long orgId, Long projectId, boolean allowDisabled)`：统一校验企划存在、归属当前组织、启停状态。
  - `isPlanningManager(Long orgId, Long userId, Project project)` / `requirePlanningManager(...)`：统一判定「企划负责人 OR 组织所有者 OR 组织管理员」，收口 `ProjectServiceImpl`（17 处）、`ItemServiceImpl`（12 处）、`TaskInstanceServiceImpl`（8 处）、`ItemTaskFlowEditor`（3 处）、`ProjectAttachmentServiceImpl`（2 处）等 25 个文件中的重复逻辑。
  - `canRejectTask(...)`：统一打回权限（下一阶段已接取执行人 OR 企划管理者）。
- **收益**：消除 60+ 处散落的 `getCreatorId()` / `OrgRole` 判断；未来调整角色或权限口径只需改一处。

### 4.2 统一用户摘要与头像解析：`UserSummaryResolver`
- **位置**：`service/user/UserSummaryResolver`（或 `service/organization/` 旁）
- **收口能力**：
  - `Map<Long, UserSummaryBO> resolveByIds(Collection<Long> userIds)`：内部一次批量查 `UserMapper` + 批量调用 `ResourceService.getResourceReadUrls(avatarFileIds, ImageResizePreset.AVATAR)`，统一兜底昵称展示规则。
  - `UserSummaryBO resolveOne(Long userId)`。
- **替换范围**：`ProjectAssembler`、`WorkshopAssembler`、`TaskInstanceAssembler`、`MemberAssembler`、`ProjectServiceImpl`、`OrgAdminOrganizationServiceImpl`、`OrganizationServiceImpl`、`UserServiceImpl` 等 8 个同时依赖 `UserMapper` + `ResourceService` 的类。
- **收益**：彻底杜绝头像缩放参数遗漏（呼应 `#343` 统一 64×64 的修补），减少约 150–200 行重复拼装代码。

### 4.3 统一分页转换工具：`PageResults`
- **位置**：`common/util/PageResults.java`
- **收口能力**：
  - `PageResults.of(Page<E> page, Function<E, R> mapper)` / `PageResults.of(Page<?> page, List<R> records)`
  - `PageResults.empty(long page, long size)`
- **替换范围**：16 个 Service 中重复 23 次的 `PageResultBO.builder().records(...).total(...).page(...).size(...)` 样板代码。

### 4.4 收口 `open/` 层的越界 Mapper 直调
- **现状问题**：
  - `OpenTaskQueryServiceImpl` 直接注入 5 个 Mapper（`TaskInstanceMapper`, `TaskSubmissionMapper`, `ItemTaskNodeMapper`, `ItemMapper`, `ProjectMapper`）。
  - `OpenTaskCommandServiceImpl` 直接注入 4 个 Mapper（`TaskInstanceMapper`, `ItemMapper`, `ProjectMapper`, `TaskSubmissionMapper`）。
- **改造方式**：
  - 把 `OpenTaskQueryServiceImpl` 中读取任务详情/流/提交版本的复用查询下沉到 `TaskQueryService` / `ItemTaskFlowService`，`OpenTaskQueryServiceImpl` 只负责把领域 BO 裁剪为 OpenAPI VO（去头像链接、去 `canManage`）。
  - `OpenTaskCommandServiceImpl` 的前置校验与结果组装委托给领域 Service，移除直接的 4 个 Mapper 依赖。

---

## 5. 阶段二：拆解 5 个巨型 Service（消除维护热点）

> 拆分期间可保留原 Service 作为薄门面（委托给新拆出的类），确保调用方和测试零破坏；等阶段三统一清理门面。

### 5.1 拆解 `OrgFileServiceImpl`（950 行，50 个 private 方法）
当前 4 个入口方法背后其实是 3 条完全独立的业务线：

| 拆分后类 | 职责 | 预计行数 |
|---|---|---:|
| `OrgFileBrowseService` | 目录树浏览（类型 → 企划 → 项目视图 / 任务视图 → 文件列表）与分页 | ~320 |
| `OrgFileDownloadService` | 选中文件/文件夹的递归展开（`expand`）与按次签发读取链接（`download`） | ~280 |
| `OrgFileDiscardService` | 文件/文件夹递归展开后的批量弃置与引用占用校验（`discard`） | ~180 |
| `OrgFileTreeSupport` | 共享的类型/企划/项目/节点/提交有效文件加载与公共数据结构 | ~150 |

- **收益**：彻底消灭 950 行巨类，浏览视图逻辑变更不再影响下载签发与删除弃置。

### 5.2 拆解 `UserServiceImpl`（589 行，14 个依赖）
按完全独立的 3 种生命周期拆分：

| 拆分后类 | 承接原方法 | 预计行数 |
|---|---|---:|
| `UserProfileService` | `getMyInfo`, `updateMyInfo`, `getConfig`, `replaceConfig`, `patchConfig`, `getMyOrganizations`, `switchOrg`, `displayNames`, `getEmailNotificationRecipient` | ~220 |
| `UserSecurityService` | `changePassword`, `resetPassword`, `bindEmail`（含事务提交后统一失效全部设备会话 + OpenAPI 密钥） | ~160 |
| `UserOnboardingService` | `registerAndCreateOrganizationByInvite`, `registerAndJoinOrganizationByInvite`, `joinOrganizationByInvite`, `getJoinOrgInviteInfo` | ~200 |

- **收益**：`UserController` 按职责直接调用对应 Service；彻底解除 `UserServiceImpl` 同时背负认证安全、组织邀请、个人偏好三套依赖的问题（依赖数从 14 降到各 4–5 个）。

### 5.3 瘦身 `ItemServiceImpl`（629 行，9 个 Mapper）
- **问题根源**：`ItemServiceImpl` 之所以注入 9 个 Mapper，是因为 `createProjectItem` 直接包办了「解析模板/草稿 → 校验原子任务 → 递增模板引用 → 创建 `ItemTaskFlow` → 批量生成 `ItemTaskNode` 和 `TaskInstance`」。
- **改造方式**：
  - 将「从模板/草稿初始化项目工作流与节点」抽成 `ItemTaskFlowInitializer`（归属工作流域 `itemtaskflow/`）。
  - `ItemServiceImpl` 只负责项目本身的生命周期：`listProjectItems` / `listProjectItemsKeyset`、`reorderProjectItems`、`completeProjectItem`、`deleteProjectItem*`、`hasSubmissionRecord`。
- **收益**：`ItemServiceImpl` 行数从 629 降至 ~320 行，Mapper 依赖从 9 个降至 3–4 个；工作流创建逻辑与 `ItemTaskFlowEditor` 归位同一业务域。

### 5.4 按 CQRS 拆解 `TaskInstance` 域（500 + 537 = 1,037 行）
将 `TaskInstanceServiceImpl` + `TaskInstanceCommandHandler` 的职责拉直，消除两层之间互相来回透传的复杂度：

| 拆分后类 | 职责 | 预计行数 |
|---|---|---:|
| `TaskQueryService` | `listItemTaskInstances`, `getTaskInstanceDetail`, `listSubmissionVersions`, `getTaskAttachmentDownload`（配合 `TaskInstanceAssembler`） | ~240 |
| `TaskDraftService` | `getTaskDraft`, `saveTaskDraft`, `submitTaskDraft`（草稿的读写与转正） | ~180 |
| `TaskCommandService` | `claimTask`, `assignTask`, `abandonTask`, `submitTask`, `proxySubmitTask`, `resetTask`, `rejectTask`（统一加锁、状态机校验、落库、触发通知/统计/Webhook） | ~380 |

- **收益**：读/草稿/状态机写三条路径边界清晰，测试也可按读/草稿/写分别组织（当前 `TaskInstanceServiceImplTest` 单文件已达 960 行）。

### 5.5 瘦身 `ProjectServiceImpl`（493 行，14 个依赖）
- 剥离已由 `PlanningAccessPolicy` 承接的权限与可见性逻辑（`isPlanningManager`、`requirePlanningManager`、`requireVisibleProject`）。
- 剥离已由 `UserSummaryResolver` 承接的负责人/成员头像与昵称组装。
- 将 `addToWorkshop` / `removeFromWorkshop` 归入 `ProjectWorkshopService`（工坊域），不再让 `ProjectServiceImpl` 跨管工坊表。
- **收益**：`ProjectServiceImpl` 降至 ~280 行，职责纯粹聚焦于企划 CRUD 与成员列表。

---

## 6. 阶段三：包结构重整与去空壳接口（结构彻底清爽）

> 在阶段一、二完成后执行，在本 PR 内按域分步提交迁移，并同步更新 [`structure.md`](structure.md)。

### 6.1 目标目录结构（`usecase / service / infra`）

```text
online/longlian/app/
├── controller/
│   ├── app/                         # 用户端 HTTP 入口
│   ├── orgadmin/                    # 组织管理端 HTTP 入口
│   ├── admin/                       # 平台管理端 HTTP 入口
│   ├── common/                      # 通用 HTTP 入口
│   └── open/                        # OpenAPI 入口 + 同包 package-private VO 裁剪辅助（取代原 8 对 OpenXxxService）
│
├── usecase/                         # 跨模块编排与页面聚合视图（纯粹业务，不含端别，只向下依赖 service/infra）
│   ├── orgfile/                     # 拆分后的 OrgFileBrowseUseCase / OrgFileDownloadUseCase / OrgFileDiscardUseCase
│   ├── taskplaza/                   # 任务广场缺人分组聚合视图
│   ├── mytask/                      # 我的待办 & 组员任务负载聚合视图
│   ├── workshop/                    # 个人工坊聚合视图与加入/退出编排
│   ├── deletion/                    # 企划/项目删除申请与审核编排
│   └── notification/                # 站内通知、来源解析与邮件 Outbox 投递编排
│
├── service/                         # 单一业务域核心实现（不依赖 usecase/，无端别撕裂）
│   ├── project/                     # PlanningAccessPolicy / ProjectService（合并 app+orgadmin）/ ProjectAttachmentService / ProjectTypeService / ProjectTypeCustomFormService
│   ├── workflow/                    # basetask/、template/（合并 app+orgadmin）、item/、flow/（含 ItemTaskFlowInitializer）、task/（Query/Draft/Command + taskstage + taskform）
│   ├── organization/                # OrganizationService / OrganizationMembershipService / MemberSubmissionStatisticsService / member/ / preset/
│   ├── user/                        # UserProfileService / UserSecurityService / UserOnboardingService / UserSummaryResolver
│   ├── auth/                        # SessionService / AdminSessionService / TokenBlacklistService / RefreshSessionStore / OpenApiKeyService
│   ├── admin/                       # 纯平台管理：AdminAccountService / AdminOrganizationService / StorageStatsService
│   └── productrelease/              # 产品版本发布
│
└── infra/                           # 纯技术基础设施（零业务依赖）
    ├── storage/                     # 原 resource/（StorageService 保留接口，含 COS/OSS/Local/Null、URL 签名与清理）
    ├── outbox/                      # 事务外异步投递引擎（OutboxHandler 保留接口）
    ├── idempotency/                 # 平台级写请求幂等（原 IdempotencyService / OpenWriteCommandService）
    ├── ratelimit/                   # 限流器（原 OpenApiRateLimitService）
    ├── mail/                        # 原 notify/（NotificationService 保留接口）
    ├── otp/                         # 验证码与邀请码策略（OTPStrategyService 保留接口）
    ├── lock/                        # 分布式锁封装
    ├── captcha/                     # 人机验证
    ├── audit/                       # 操作日志记录
    ├── scheduled/                   # 定时任务执行日志
    └── system/                      # 系统基础信息
```

### 6.2 清理 1:1 空壳接口与透传服务的落地策略
- **保留接口的白名单**：`StorageService`、`OTPStrategyService`、`NotificationService`、`OutboxHandler`。
- **其余业务类**：不再建 `XxxService` 接口 + `impl/XxxServiceImpl`，直接在对应域包下放具体类；域内专属的辅助类（如 `ItemTaskFlowEditPlanner`、`OrgFileTreeSupport`）采用 **package-private（默认访问级别）** 放在同包内，用 Java 包可见性天然隔离内部实现，比 `impl/` 子包更简洁且真正能防外部误引用。
- **消除 `service/open/` 透传层**：原 8 对 `OpenXxxService` / `OpenXxxServiceImpl` 拆解收回 `controller/open/`（直接调用下层 `usecase/` / `service/` 并在同包内做 VO 裁剪）；`OpenApiKeyService` 归入 `service/auth/`；幂等与限流归入 `infra/idempotency/` 与 `infra/ratelimit/`。
- **预计瘦身效果**：原 `service/` 下的 **177 个文件**按三层拆清、去空壳接口并移除 8 对 Open 透传类后，业务与基础设施总文件数降至 **~100–110 个**（减少约 40%），目录层级压平到 2–3 层，且依赖方向完全单向可验证。

### 6.3 `pojo/bo/` 随阶段三同步按业务域整理
阶段一、二保持 `pojo/bo/` 目录不动，避免与业务重构交织；阶段三按域迁移时，同步把对应业务域的 BO 从 `bo/app/`、`bo/orgadmin/` 归位到统一的 `pojo/bo/<业务域>/`：

| 目标 `pojo/bo/` 目录 | 归并来源 |
|---|---|
| `bo/project/` | `bo/app/project` + `bo/orgadmin/project` + `bo/app/projectworkshop` + `bo/orgadmin/projecttype` |
| `bo/workflow/` | `bo/orgadmin/basetask` + `bo/app/tasktemplate` + `bo/orgadmin/tasktemplate` + `bo/app/item` + `bo/app/itemtaskflow` + `bo/app/taskinstance` + `bo/app/mytask` + `bo/app/taskplaza` |
| `bo/organization/` | `bo/orgadmin/organization` + `bo/orgadmin/member` + `bo/orgadmin/presetfield` + `bo/orgadmin/presettag` + `bo/orgadmin/file` |
| `bo/user/` | `bo/app/user` |
| `bo/auth/` | `bo/app/session` |
| `bo/notification/` | `bo/app/notification` |
| `bo/admin/`、`bo/deletion/`、`bo/productrelease/`、`bo/common/` | 保持现状（仅清理重复类型） |

> 注：DTO 与 VO 仍严格按端别保留在 `pojo/dto/<端别>/`、`pojo/vo/<端别>/`，确保接口契约与 OpenAPI 文档结构稳定。

---

## 7. 分步提交路线图（均在本 PR 内按步提交，从 Step-1 起步）

所有改造均在当前 PR 分支内按步提交，每步保持单一主题、独立 commit，并遵循「改完即跑全量单元 + API 测试」：

| 序号 | 阶段 | 提交主题 | 主要改动范围 | 风险 |
|---:|---|---|---|---|
| Step-1 | 阶段 1（起步） | 抽离 `PlanningAccessPolicy` 与 `PageResults` | 新增 2 个支撑类，替换 `project` / `item` / `taskinstance` 重复权限与分页逻辑 | 低 |
| Step-2 | 阶段 1 | 抽离 `UserSummaryResolver` | 新增用户摘要/头像批量解析器，替换 8 个 Assembler/Service 的重复拼装 | 低 |
| Step-3 | 阶段 1 | 收口 `open/` 越界 Mapper 直调 | 清理 `OpenTaskQueryServiceImpl` / `OpenTaskCommandServiceImpl` 的 4–5 个直调 Mapper | 低 |
| Step-4 | 阶段 2 | 拆分 `OrgFileServiceImpl`（950 行） | 拆为 Browse / Download / Discard + TreeSupport，原类退化为薄门面或直接替换 | 低 |
| Step-5 | 阶段 2 | 拆分 `UserServiceImpl`（589 行） | 拆为 Profile / Security / Onboarding 三个服务，移除 `ServiceImpl` 继承 | 中 |
| Step-6 | 阶段 2 | 瘦身 `ItemServiceImpl`（629 行） | 剥离工作流初始化为 `ItemTaskFlowInitializer`，Mapper 依赖 9 → 3~4 | 中 |
| Step-7 | 阶段 2 | 拆解 `TaskInstance`（1,037 行） | 拆为 `TaskQueryService` / `TaskDraftService` / `TaskCommandService` | 中 |
| Step-8 | 阶段 2 | 瘦身 `ProjectServiceImpl`（493 行） | 移出工坊操作到工坊用例，清理冗余依赖 | 低 |
| Step-9 | 阶段 3 | 迁出 `infra/` 纯技术设施 | 将 `resource(storage)`、`outbox`、`idempotency`、`ratelimit`、`notify(mail)`、`otp`、`lock`、`captcha`、`audit`、`scheduled`、`system` 移出 `service/` 至 `infra/` | 低 |
| Step-10a | 阶段 3 | 归位 `service/project/` + `service/workflow/`（含 BO） | 合并 `app`/`orgadmin` 同名域，去 1:1 空壳接口与 `impl/`，归位对应 `pojo/bo/` | 中 |
| Step-10b | 阶段 3 | 归位 `service/organization/`、`user/`、`auth/`（含 BO） | 完成剩余核心领域迁移与去接口化（含 `OpenApiKeyService` 归入 `service/auth/`），清理残留 `ServiceImpl`/`IService` | 中 |
| Step-10c | 阶段 3 | 成型 `usecase/` 并收回 `open/` 透传层 | 将 `orgfile`、`taskplaza`、`mytask`、`workshop`、`deletion`、`notification` 归位 `usecase/`；将原 8 对 `OpenXxxService` 裁剪逻辑收回 `controller/open/`；用事务内事件解耦跨模块副作用，同步更新 [`structure.md`](structure.md) | 中 |

### 每步提交的强制验收项
1. 所有受影响模块的单元测试通过 + 补齐新拆分组件的单元测试（确保 DeepSource 覆盖率不降）。
2. 全量 API 集成测试通过（验证 HTTP 路由、序列化字段、错误码、权限零回归）。
3. 静态检查通过（DeepSource 无新增阻断项，无循环依赖）。

---

## 8. 已确认的架构决策

1. **轻量三层单向依赖（`usecase / service / infra`）**：不搞重度 DDD（不写充血实体、Repository、VO 包装），用直白的三层单向依赖区分「跨模块编排与聚合视图」「单模块核心实现」「纯技术基础设施」；简单 CRUD 允许 `controller → service` 直达；`open/` 响应裁剪收回 `controller/open/`（`OpenApiKeyService` 归 `service/auth/`，幂等与限流归 `infra/`）；跨模块副作用用 Spring 事务内 `ApplicationEvent` 解耦。
2. **去掉 1:1 空壳接口**：仅对 `StorageService`、`OTPStrategyService`、`NotificationService`、`OutboxHandler` 保留接口；其余单一实现类改为域根具体类，域内辅助类使用 package-private 替代 `impl/` 子包。
3. **禁止 `ServiceImpl`，数据库操作全归 Mapper 层**：移除存量 6 处 `ServiceImpl` 与 3 处 `IService` 继承；所有数据库读写（含 `LambdaQueryWrapper` / `LambdaUpdateWrapper`）下沉至 Mapper 层 `default` 方法或显式方法，由业务层调用。在 Step-1 ~ Step-10c 触及对应模块时同步完成迁移。
4. **`pojo/bo/` 随阶段三同步整理**：阶段一、二不动 `pojo/bo/`；阶段三按业务域与 `service/` 同步归位（见 6.3 节）。
5. **同 PR 分步提交，优先快速消除重复代码**：全部步骤在当前 PR 内按步提交，从阶段一 **Step-1（`PlanningAccessPolicy` + `PageResults`）→ Step-2（`UserSummaryResolver`）→ Step-3（收口 `open/` 直调 Mapper）** 顺序起步。
