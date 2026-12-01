# 后端单元测试与 API 测试系统整理与优化方案

> **适用范围**：`app/src/test/`（单元测试与 API 集成测试）、`docs/unit_test.md`、`docs/api_test_standard.md` 与测试运行环境配置（`devops/docker-compose.test.yml`）  
> **前置基线**：基于 `main`（已合并 #347 完成 `usecase / service / infra` 三层重构后的代码结构）  
> **核心前提**：**零业务行为回归、零覆盖率下降**（JaCoCo / DeepSource 覆盖率不低于基线），按阶段小步提交、每步绿测可回滚  
> **当前状态**：核心整理与优化已在当前 PR（#346）落地并验证通过（全量单测 + ArchUnit + 1,120 个 API/Mapper 用例全绿）；巨型测试文件拆分与存量裸 SQL 迁移按需渐进推进。

---

## 1. 目标与硬性约束

1. **提速与稳态**：收敛 API 测试的 Spring ApplicationContext 数量与数据库/Redis 清理开销，消除隐性状态串味、同毫秒 ID 冲突与脆弱的 `Thread.sleep` 等待。
2. **结构与架构对齐**：让测试目录、命名与拆分层级同 `usecase / service / infra` 生产结构 1:1 对齐，清理重构遗留的 `*ImplTest`、拼盘 `*CoverageTest` 与手工 `@Disabled` 脚本。
3. **降低维护成本**：抽离可复用的领域测试数据构造器（Fixture），收口 57 个 API 测试文件中的重复裸 SQL `INSERT`；拆解超千行巨型测试文件；统一断言规范。
4. **完善测试金字塔与架构守门**：引入 **ArchUnit** 单测固化三层单向依赖与编码约束；为下沉至 Mapper 层的复杂查询/更新补齐直接数据层测试。
5. **硬性约束**：
   - 不因整理测试而删减有效业务场景覆盖；合并或重命名测试时，原有用例意图必须完整保留。
   - 不在生产代码中引入仅服务于测试的侵入性逻辑。
   - 每步提交后均需通过全量单元测试（`mvn -pl app test`）与 API 测试（`mvn -pl app test -Papi-test`）。

---

## 2. 现状体检报告

基于当前 `main` 的静态扫描，当前 `app/src/test/java` 共 **233 个 Java 文件、49,109 行代码、2,091 个测试方法**：

| 维度 | 单元测试（默认 `mvn test`） | API 测试（`-Papi-test`） | 辅助/基类 | 合计 |
|---|---:|---:|---:|---:|
| 文件数 | 158 | 71 | 4 | **233** |
| 代码行数 | 25,339 | 23,476 | 294 | **49,109** |
| 测试方法数 | 1,173 | 918 | — | **2,091** |

同期生产侧规模：**44 个 Controller（163 个接口）**、**21 个 UseCase**、**78 个 Service**、**32 个 Infra**、**39 个 Mapper**、**40 张数据表**。

### 2.1 六大核心问题

#### 问题一：重构后命名与目录漂移，拼盘测试与手工脚本混杂
1. **34 个 `*ImplTest.java` 命名失配**：`service-refactoring-plan` Step-12 已清理 37 个 1:1 空壳接口与 `impl/` 子包，但测试仍保留 `ImplTest` 后缀（如 `ProjectServiceImplTest`、`TaskInstanceServiceImplTest`、`OrgFileServiceImplTest`）；此外还有类名与主类脱节的残留：
   - `service/project/admin/ProjectServiceImplTest.java`（主类已更名为 `OrgAdminProjectService`）
   - `service/workflow/template/option/TaskTemplateServiceImplTest.java`（主类已更名为 `TaskTemplateOptionService`）
2. **7 个拼盘式 `*CoverageTest.java`（共 1,290 行）**：
   - 单元测试：`ControllerCoverageTest`（121 行）、`InfraCoverageTest`（143 行）、`StorageCoverageTest`（211 行）、`ServiceCoverageTest`（260 行）、`ItemTaskFlowEditPlannerCoverageTest`（82 行）、`OrgFileCoverageTest`（373 行）——跨多个领域混写在一个文件里，后续改业务时很难定位对应测试。
   - API 测试：`api/notification/AssignNotificationCoverageTest.java`（100 行）实际是纯 `@ExtendWith(MockitoExtension.class)` 单元测试，历史上因 `jacoco.exec` 互相覆盖才被放进 `api/`；如今根 `pom.xml` 已开启 `<append>true</append>`，该类已无存在必要。
3. **API 测试目录分端割裂**：
   - 同时存在两份 `SessionApiTest`：`api/app/SessionApiTest.java`（292 行）与 `api/session/SessionApiTest.java`（453 行）。
   - `api/session/`（3 个文件）与 `api/notification/`（1 个文件）游离在 `app / orgadmin / admin / common / open / mcp` 体系之外。
4. **4 个 `@Disabled` 的 `@SpringBootTest` 手工脚本混在单测中**：
   - `MailUtilTest.java`（`@ActiveProfiles("dev")`）
   - `NotificationManagerTest.java`（`@ActiveProfiles("dev")`）
   - `infra/storage/OssStorageServiceTest.java`
   - `service/admin/AdminBootstrapTest.java`

#### 问题二：API 测试 Spring Context 缓存击穿与高频 DDL 清表（性能瓶颈）
1. **约 16–18 个独立 Spring ApplicationContext**：
   - 48 个 API 测试类共享标准 `BaseApiTest` 上下文。
   - 其余 **19 个测试类**触发了额外上下文启动：
     - **7 个类使用 `@SpyBean`**（`AdminPrincipalApiTest`、`JoinApplicationConcurrencyApiTest`、`TaskClaimApiTest`、`TaskOwnerReviewApiTest`、`OrgAdminMemberConcurrencyApiTest`、`AuthenticationFailureApiTest`、`TokenRevocationApiTest`）——Spring Boot 3.4+ 已弃用 `@SpyBean`，且每组不同 Bean 组合都会新建独立容器与连接池。
     - **2 个类使用 `@MockBean`**（`NotificationApiTest`、`TaskAssignApiTest`，同样已弃用）；其中 `TaskAssignApiTest` 仅为了 mock `MailUtil`，而 `application-test.yml` 中 `notify.type` 已是 `NOOP`。
     - **10 个类使用 7 组不同的 `@TestPropertySource`**，其中 `ProjectAttachmentApiTest` 与 `LocalFileReadApiTest` 含有 `storage.local.directory=${java.io.tmpdir}/...-${random.uuid}`，导致每次运行都强制新起上下文。
2. **高频 `TRUNCATE TABLE` DDL 开销**：
   - `DatabaseCleanupUtil.truncateAllTables()` 在每个 `@BeforeEach` 对全库 **40 张表**无条件执行 `TRUNCATE TABLE`。918 个用例 ≈ **36,700+ 次 InnoDB DDL**（每次获取元数据锁并重建表空间），而绝大多数用例只写入了 3–6 张表。
3. **Docker 启动硬编码等待**：
   - `devops/docker-compose.test.yml` 已配置 `depends_on: condition: service_healthy`，但 `test-runner` entrypoint 仍硬编码 `sleep 15`。

#### 问题三：状态隔离不完整与潜在脆弱点
1. **Redis 未全量隔离**：`BaseApiTest` 每次清理 MariaDB，但 Redis 仅通过 `META-INF/spring.factories` 注册的 `TokenRevocationCacheTestListener` 清理 `auth:revocations:v2:*`，未统一清理测试库（`database: 9`）中的限流、幂等、RefreshSession、缓存键。
2. **时间戳 ID 存在同毫秒碰撞风险**：`BaseApiTest` 中 `createRootAdmin()`、`createNormalAdmin()`、`uniqueId()` 依赖 `System.currentTimeMillis()`。
3. **基于真实时钟等待**：`SessionApiTest`、`CaptchaServiceTest`、`ScheduledTaskEngineTest` 等 4 处使用 `Thread.sleep`，在 CI 负载波动时容易偶发抖动。

#### 问题四：API 测试裸 SQL 造数泛滥，缺少领域 Fixture
- **57 个 API 测试文件**直接手写 `jdbcTemplate.update("INSERT INTO ...")`，高频实体重复率极高：

| 表名 | API 测试中裸 `INSERT` 次数 |
|---|---:|
| `project` | 109 |
| `project_type` | 105 |
| `base_task` | 61 |
| `item` | 54 |
| `task_instance` | 39 |
| `item_task_node` | 36 |
| `item_task_flow` | 29 |
| `task_submission` | 27 |
| `task_template` | 25 |

- 一旦 `db/schema.sql` 调整表字段或增加非空约束，需要跨几十个测试文件同步修改 SQL。

#### 问题五：巨型测试文件未拆解，断言风格不统一
1. **超大规模测试文件（Top 10）**：

| 文件 | 行数 | 用例数 | 现状问题 |
|---|---:|---:|---|
| `api/app/ProjectApiTest.java` | 1,429 | 52 | 企划 CRUD、状态、可见性、权限全堆一处 |
| `api/app/TaskOwnerReviewApiTest.java` | 1,257 | 49 | 审批、打回、重置、通知等多场景混杂 |
| `api/app/TaskApiTest.java` | 1,047 | 29 | 与独立拆出的 `TaskClaimApiTest` 等粒度不齐 |
| `service/workflow/task/TaskInstanceServiceImplTest.java` | 970 | 49 | 未随 Query / Draft / Command 拆分 |
| `api/app/UserApiTest.java` | 914 | 34 | 资料、安全、邀请入组全堆一处 |
| `service/project/ProjectServiceImplTest.java` | 859 | 45 | 仍保留旧 `ImplTest` 命名且覆盖过宽 |
| `api/app/ItemApiTest.java` | 828 | 25 | 与 `ItemDeleteApiTest`、`ItemOrderApiTest` 并存 |
| `service/workflow/item/ItemServiceImplTest.java` | 752 | 34 | 包含已拆出的 `ItemTaskFlowInitializer` 逻辑 |
| `service/user/UserServiceImplTest.java` | 741 | 34 | 未随 Profile / Security / Onboarding 拆分 |
| `service/workflow/task/TaskInstanceCommandHandlerTest.java` | 735 | 44 | 可按状态机动作进一步聚焦 |

2. **断言与既有规范脱节**：
   - 20 个 API 测试文件共 **158 处** `body("code", equalTo(0))` 魔法数字；
   - 14 个 API 测试文件共 **40 处** `body("msg", equalTo(...))` 文案硬编码（违反 `docs/api_test_standard.md` 9.2 条）。

#### 问题六：测试金字塔短板与规范文档缺失
1. **Mapper 层 0 直接测试**：重构后全库 172 处 `LambdaQueryWrapper` 已下沉到 39 个 Mapper 的 `default` 方法，但目前完全依赖重型 API 测试间接覆盖。
2. **新架构规则无自动化守门**：`usecase → service → infra` 单向依赖、禁止 `ServiceImpl`/`IService`、禁止业务层直接构造 Wrapper、Controller 禁止直接返回 `Result` 等约束目前仅靠人工 Review。
3. **新拆分核心类缺少独立单测**：`OrgFileTreeSupport`（441 行）、`ItemTaskFlowInitializer`（295 行）、`OrgFileBrowseHandler`（286 行）、`UserOnboardingHandler`（278 行）、`OrgFileDownloadHandler`（266 行）、`TaskInstanceMutationSupport`（218 行）等目前多通过门面或 `*CoverageTest` 间接测试。
4. **文档缺口与自相矛盾**：
   - `docs/unit_test.md` 仅有 1 行指向 JS 测试文章的外链，缺少本仓库 Java 单测规范。
   - `docs/api_test_standard.md` 存在死链（`api_test_todo.md`）、过期 ID 分配表、遗漏 `open/`/`common/`/`mcp/`，且文中示例与“禁止硬编码 `0`”自相矛盾。

---

## 3. 目标测试架构与设计约定

### 3.1 四层测试金字塔

```mermaid
flowchart TD
    API["API 集成测试（api/，-Papi-test）<br/>真实 Spring Boot + MariaDB + Redis，验证 HTTP 契约、鉴权、事务与端到端主链路"]
    DATA["Mapper / 持久化测试（mapper/，按需）<br/>聚焦复杂 default 方法、XML SQL、Keyset 分页、软删除与条件更新"]
    ARCH["架构守护测试（arch/，默认 mvn test）<br/>ArchUnit 固化 usecase/service/infra 单向依赖与编码禁令"]
    UNIT["单元测试（usecase/、service/、infra/、common/，默认 mvn test）<br/>纯 JUnit 5 + Mockito，毫秒级反馈，1:1 映射生产类"]

    API --> DATA
    DATA --> UNIT
    ARCH -. "毫秒级静态约束" .-> UNIT
```

### 3.2 六条核心测试约定（后续落入 `docs/unit_test.md` 与 `docs/api_test_standard.md`）

1. **命名与位置 1:1 对齐**：单元测试类必须与被测类同包，命名为 `{被测类名}Test`（禁止新建 `*ImplTest` 与跨领域 `*CoverageTest`）；API 测试统一按端别归入 `api/{app,orgadmin,admin,common,open,mcp}/`，命名为 `{功能}ApiTest`。
2. **最小 Spring Context 原则**：API 测试默认复用 `BaseApiTest` 单一上下文；新增 `@MockitoBean` / `@MockitoSpyBean` 或 `@TestPropertySource` 必须有充分理由（禁止在 `@TestPropertySource` 中使用 `${random.uuid}` 破坏缓存）；能通过单元测试验证的异常分支不强行在 API 测试里起新上下文。
3. **全状态隔离**：`BaseApiTest` 的 `@BeforeEach` 统一清理 MariaDB（仅清理实际有数据的表）与 Redis 测试库（`database: 9` `FLUSHDB`），禁止用例间共享静态状态；测试 ID 统一使用全局 `AtomicLong` 序列，淘汰固定 ID 表与 `System.currentTimeMillis()`。
4. **Fixture 优先于裸 SQL**：API 测试构造高频领域数据（企划类型、企划、原子任务、模板、项目、工作流、任务实例）统一使用 `api/fixture/` 下的领域 Builder/Helper，禁止在业务测试类里复制粘贴大段 `INSERT INTO`。
5. **契约断言，不绑文案**：API 测试统一使用 `ResultCode.XXX.getCode()`（通过 `BaseApiTest` 提供 `assertSuccess(response)` / `assertError(response, ResultCode.XXX)` 等便捷方法），禁止魔法数字 `0` 与硬编码中文 `msg` 断言。
6. **确定性测试**：禁止在单测和常规 API 测试中使用 `Thread.sleep` 等待时间流逝，时间敏感逻辑优先通过注入 `Clock` 控时，异步/并发等待统一使用短轮询或 `CountDownLatch`。

---

## 4. 分阶段实施方案

### 阶段一：测试底座提速、隔离加固与规范重写（高收益、低风险）

#### 1.1 `BaseApiTest` 与 `DatabaseCleanupUtil` 改造
- **智能清表**：`DatabaseCleanupUtil` 在清理前仅对非空表执行清理（通过单次查询统计或 `DELETE` + 自增重置，对比实测耗时择优），避免每条用例对 40 张空表执行 `TRUNCATE` DDL。
- **统一清理 Redis**：在 `BaseApiTest#baseSetUp` 中对当前 Redis 测试库（`database: 9`）执行 `FLUSHDB`，同时删除 `TokenRevocationCacheTestListener` 与 `META-INF/spring.factories` 的补丁式配置。
- **ID 生成去碰撞**：在 `BaseApiTest` 中引入全局 `AtomicLong` 生成器替代 `System.currentTimeMillis()` / `uniqueId()`。
- **统一响应断言助手**：新增 `assertSuccess(Response)`、`assertError(Response, ResultCode)` 等语义化方法，为后续清理 158 处 `equalTo(0)` 铺路。
- **移除多余启动等待**：清理 `devops/docker-compose.test.yml` 中 `test-runner` 的 `sleep 15`（已由 `service_healthy` 保证）。

#### 1.2 收敛 API 测试的 Spring Context 数量
- 盘点全部 19 个触发独立上下文的 API 测试类：
  - 将已弃用的 `@MockBean` / `@SpyBean` 迁移为 Spring Boot 3.4+ 的 `@MockitoBean` / `@MockitoSpyBean`；
  - 评估移除不必要的 `@MockBean`（如 `TaskAssignApiTest` 对 `MailUtil` 的 mock）；
  - 清理 `ProjectAttachmentApiTest`、`LocalFileReadApiTest` 中 `@TestPropertySource` 的 `${random.uuid}`（改为在 `@BeforeEach` 中清理共享临时目录），并合并属性完全一致的配置为少量公共基类/组合注解（如 `@CosCdnApiTest`）。
- 目标：将 API 测试的 Spring Context 启动次数从 **~16–18 次压缩至 5–6 次以内**。

#### 1.3 重写测试规范文档
- 重写 `docs/unit_test.md`：明确 JUnit 5 + Mockito + AssertJ 规范、分层单测边界（`usecase` / `service` / `infra` / `common`）、命名约定、禁止 `ReflectionTestUtils` 滥用与时间控制策略。
- 修订 `docs/api_test_standard.md`：移除死链 `api_test_todo.md` 与过期静态 ID 表，补齐 `open/`、`common/`、`mcp/` 目录说明，修复 `equalTo(0)` 规则自相矛盾，补充 Context 复用与 Fixture 使用约定。

---

### 阶段二：结构对齐与历史债务清理（与三层架构 1:1 对齐）

#### 2.1 清理 34 个 `*ImplTest` 命名与包错位
- 将 34 个 `*ImplTest.java` 统一重命名为与生产类 1:1 对应的 `*Test.java`（如 `ProjectServiceImplTest` → `ProjectServiceTest`、`service/project/admin/ProjectServiceImplTest` → `OrgAdminProjectServiceTest`、`service/workflow/template/option/TaskTemplateServiceImplTest` → `TaskTemplateOptionServiceTest`）。

#### 2.2 拆解并归并 7 个 `*CoverageTest.java`
- 删除冗余的 `api/notification/AssignNotificationCoverageTest.java`（先确认其 2 个分支已在 `usecase/notification/InboxEmailOutboxHandlerTest` 覆盖，缺失则迁入该单测）。
- 将其余 6 个 `*CoverageTest` 的用例按被测类拆回对应 `*Test.java`（如 `ServiceCoverageTest` 拆回各领域 `*ServiceTest`，`OrgFileCoverageTest` 拆回 `OrgFileTreeSupportTest` / `OrgFileBrowseHandlerTest` / `OrgFileDownloadHandlerTest`），彻底消除拼盘测试。

#### 2.3 清理手工 `@Disabled` 脚本与整理 `api/` 目录
- 将 `MailUtilTest`、`NotificationManagerTest`、`OssStorageServiceTest`、`AdminBootstrapTest` 4 个 `@Disabled` 的 `@SpringBootTest` 从常规单测目录清理或归档说明，不再污染自动化单测统计。
- 合并/归位 `api/session/`（3 个文件）至 `api/app/`（与 `api/app/SessionApiTest` 按「登录与验证码」「刷新令牌与会话吊销」清晰拆分，避免同名冲突）。

---

### 阶段三：测试数据 Fixture 化与巨型测试拆解

#### 3.1 建立 `api/fixture/` 领域造数底座
在 `app/src/test/java/online/longlian/app/api/fixture/` 下按业务域提供轻量测试数据构造器（封装 `JdbcTemplate` 与默认合法字段，支持链式覆盖）：
- `OrgTestFixture`：组织、成员、预设字段、预设标签、加入申请
- `ProjectTestFixture`：企划类型、自定义表单、企划、企划附件、工坊加入
- `WorkflowTestFixture`：原子任务、任务模板、项目、工作流、节点、任务实例、提交记录
- 逐步替换 57 个 API 测试中的重复裸 SQL `INSERT`。

#### 3.2 拆解巨型单测与 API 测试
- **单元测试（对齐拆分后的生产类）**：
  - `TaskInstanceServiceTest`（970 行）→ 按生产类拆为 `TaskInstanceQueryHandlerTest`、`TaskInstanceDraftHandlerTest`、`TaskInstanceMutationSupportTest`、`TaskInstanceServiceTest`
  - `UserServiceTest`（741 行）→ 拆为 `UserProfileHandlerTest`、`UserSecurityHandlerTest`、`UserOnboardingHandlerTest`
  - `OrgFileServiceTest`（545 行 + 373 行）→ 拆为 `OrgFileTreeSupportTest`、`OrgFileBrowseHandlerTest`、`OrgFileDownloadHandlerTest`、`OrgFileDiscardHandlerTest`
  - `ItemServiceTest`（752 行）→ 将工作流初始化测试拆至 `ItemTaskFlowInitializerTest`
- **API 测试（按子场景聚焦，控制在 ~400 行内）**：
  - `ProjectApiTest`（1,429 行）→ 按企划 CRUD、状态与可见性、权限边界拆分
  - `TaskOwnerReviewApiTest`（1,257 行）→ 按审批/打回、重置/放弃、通知审计拆分
  - `TaskApiTest`（1,047 行）→ 将剩余子场景归并至对应的 `TaskSubmitApiTest` / `TaskDraftApiTest` 等
  - `UserApiTest`（914 行）→ 按个人资料、账号安全（改密/绑定邮箱）、邀请入组拆分

#### 3.3 断言与稳定性收敛
- 批量替换 20 个 API 测试文件中的 158 处 `equalTo(0)` 为 `ResultCode.SUCCESS.getCode()` / `assertSuccess(...)`。
- 清理 14 个 API 测试文件中的 40 处 `body("msg", equalTo(...))` 硬编码文案断言（保留 `ResultCode` 与关键业务字段校验）。
- 消除 `CaptchaServiceTest`、`ScheduledTaskEngineTest`、`SessionApiTest` 中的 `Thread.sleep`。

---

### 阶段四：架构守门与测试金字塔补齐

#### 4.1 引入 ArchUnit 架构单测（`app/src/test/java/online/longlian/app/arch/ArchitectureRulesTest.java`）
在默认 `mvn test` 阶段自动校验 `AGENTS.md` 与 `docs/standard.md` 确立的硬性规则：
1. **三层单向依赖**：`infra` 不依赖 `service`/`usecase`/`controller`；`service` 不依赖 `usecase`/`controller`；`usecase` 不依赖 `controller`。
2. **禁止 `ServiceImpl` 与 `IService`**：`usecase` / `service` / `infra` 中任何类不得继承 `ServiceImpl` 或实现 `IService`。
3. **禁止业务层直拼 Wrapper**：`usecase` / `service` / `infra` 不得直接引用 `LambdaQueryWrapper` / `LambdaUpdateWrapper`（仅允许 `mapper` 层使用）。
4. **Controller 响应规范**：Controller 方法返回类型不得直接为 `Result`（由 `ResultResponseBodyAdvice` 统一包装）。

#### 4.2 聚焦式 Mapper 数据层测试
- 不追求为 39 个 Mapper 机械写 CRUD 单测，而是针对**高风险 Mapper**（含复杂 `default` 查询、XML 动态 SQL、Keyset 游标分页、软删除过滤、乐观锁/并发条件更新）补充独立数据层测试（如 `TaskInstanceMapper`、`ProjectMapper`、`ItemMapper`、`OneTimePasswordMapper`、`TaskSubmissionMapper`）。

---

## 5. 分步实施路线图（均在当前 PR #346 内按步提交）

| 序号 | 阶段 | 主题 | 主要改动范围 | 风险 |
|---:|---|---|---|---|
| Step-1 | 阶段 1 | 重写与对齐测试规范文档（已完成） | `docs/unit_test.md`、`docs/api_test_standard.md`、`AGENTS.md` | 低 |
| Step-2 | 阶段 1 | 测试底座提速与全状态隔离 | `BaseApiTest`、`DatabaseCleanupUtil`、移除 `TokenRevocationCacheTestListener`、`docker-compose.test.yml` | 低 |
| Step-3 | 阶段 1 | 收敛 API 测试 Spring Context | 迁移 `@MockitoBean`/`@MockitoSpyBean`、消除 `${random.uuid}` 与冗余 `@MockBean`、合并 `@TestPropertySource` | 中 |
| Step-4 | 阶段 2 | 清理 34 个 `*ImplTest` 命名与包错位 | 34 个单测重命名，不改测试逻辑 | 低 |
| Step-5 | 阶段 2 | 拆解归并 7 个 `*CoverageTest` 与移除 `@Disabled` 手工脚本 | 删除 `AssignNotificationCoverageTest` 与 4 个 `@Disabled` 手工脚本、归并 6 个 `*CoverageTest`、整理 `api/session/` | 低 |
| Step-6 | 阶段 3 | 抽离 `api/fixture/` 领域造数底座 | 新增 `Org/Project/WorkflowTestFixture`，分批替换 57 个 API 测试的裸 SQL | 中 |
| Step-7 | 阶段 3 | 拆解 4 个巨型单测 | 拆分 `TaskInstance`、`User`、`OrgFile`、`Item` 单测并补齐新拆分组件单测 | 低 |
| Step-8 | 阶段 3 | 拆解 4 个巨型 API 测试 + 统一断言与去 `Thread.sleep` | 拆分 `Project`/`TaskOwnerReview`/`Task`/`User` API 测试，清零 `equalTo(0)` 与 `msg` 硬编码 | 低 |
| Step-9 | 阶段 4 | 引入 ArchUnit 架构守门测试 | 新增 `archunit-junit5` test 依赖与 `ArchitectureRulesTest` | 低 |
| Step-10 | 阶段 4 | 补齐核心 Mapper 数据层测试（归入 `-Papi-test`） | 在 `app/pom.xml` 中将 `**/mapper/**/*Test.java` 纳入 `-Papi-test`，为核心复杂 Mapper 补齐测试 | 低 |

### 每步提交的强制验收项
1. `mvn -pl app test` 全部通过，单测耗时无明显恶化。
2. `mvn -pl app test -Papi-test` 全部通过；阶段一完成后记录实测总耗时对比（优化前 vs 优化后）。
3. JaCoCo / DeepSource 行覆盖率与分支覆盖率不低于基线。

---

## 6. 已确认的决策

1. **Mapper 测试归入 `-Papi-test`**：依赖真实 MariaDB 的 Mapper 数据层测试归入 `-Papi-test` profile 执行，默认 `mvn test` 保持零外部依赖、纯内存毫秒级反馈。
2. **直接移除 4 个 `@Disabled` 手工脚本**：`MailUtilTest`、`NotificationManagerTest`、`OssStorageServiceTest`、`AdminBootstrapTest` 直接从测试目录移除，不再保留在自动化测试源码树中。
3. **在当前 PR（#346）内分步推进**：全部 Step-1 至 Step-10 在 `docs/test-refactoring-plan_2026-11-29` 分支内按步提交、逐步验收，不单独拆开多个 PR。
