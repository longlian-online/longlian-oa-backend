# 架构门禁说明

本文档整理白箱后端当前的架构守门测试与 CI 自动化门禁，明确每道防线的检查原理、现行规则、豁免边界以及新增规则的演进约定。

后端架构门禁由三层防线构成：
1. **ArchUnit 架构守门测试**：编译后直接分析 `.class` 字节码，随单元测试在本地与 CI 强阻断；
2. **CI 契约与演练门禁**：覆盖全量 API 集成测试、OpenAPI 破坏性变更拦截、黑盒 E2E 与数据库增量迁移预演；
3. **DeepSource 静态分析与覆盖率门禁**：覆盖代码质量、安全、密钥扫描及 JaCoCo 测试覆盖率。

---

## 一、ArchUnit 与字节码架构守门测试

### 实现与运行方式

- **测试类**：
  - `app/src/test/java/online/longlian/app/arch/ArchitectureRulesTest.java`（分层依赖、鉴权与序列化契约守门）
  - `app/src/test/java/online/longlian/app/arch/ExternalIoInLoopRulesTest.java`（循环内外部资源 IO 守门）
  - `app/src/test/java/online/longlian/app/arch/TestHygieneRulesTest.java`（测试卫生与反刷覆盖率字节码守门）
- **依赖**：`com.tngtech.archunit:archunit-junit5` + Spring ASM `ClassReader`
- **工作原理**：编译后直接分析 `target/classes` 与 `target/test-classes` 字节码，在内存中构建类依赖图、循环跳转、注解与断言调用闭包，以常规 JUnit 5 用例断言约束条件。
- **运行命令**：
  ```bash
  # 仅运行架构与测试卫生守门测试
  ./mvnw -pl app -am test -Dtest=ArchitectureRulesTest,ExternalIoInLoopRulesTest,TestHygieneRulesTest -Dsurefire.failIfNoSpecifiedTests=false

  # 随全量单元测试一起运行（CI 默认执行）
  ./mvnw test
  ```

### 现行生产架构规则清单

| 规则方法 | 分类 | 约束内容 | 守门原因 | 当前豁免 |
| --- | --- | --- | --- | --- |
| `infraLayerShouldNotDependOnBusinessOrControllerLayers` | 分层依赖 | `..app.infra..` 禁止依赖 `..app.service..`、`..app.usecase..`、`..app.controller..` | 保持基础设施层零业务依赖，可被任意上层安全复用 | 无 |
| `serviceLayerShouldNotDependOnUsecaseOrControllerLayers` | 分层依赖 | `..app.service..` 禁止依赖 `..app.usecase..`、`..app.controller..` | 保持 `controller → usecase → service → infra` 单向依赖，防止领域层反向耦合编排层 | 存量 3 个跨模块通知/负载查询类（`ClaimedTaskLoadService`、`InboxNotificationService`、`AdminReviewNotificationPublisher`），待后续事件解耦后收口 |
| `usecaseLayerShouldNotDependOnControllerLayer` | 分层依赖 | `..app.usecase..` 禁止依赖 `..app.controller..` | 编排层不含端别概念，禁止反向依赖入口层 | 无 |
| `businessLayersShouldNotUseMyBatisPlusServiceImplOrIService` | ORM 边界 | `..app.usecase..`、`..app.service..`、`..app.infra..` 禁止继承 `ServiceImpl` 或实现 `IService` | 防止业务层暴露通用 CRUD，统一将数据库操作收敛至语义化 Mapper 方法（见 [项目规范](standard.md)） | 无 |
| `controllerEndpointsShouldNotReturnResultDirectly` | 响应契约 | `..app.controller..` 下标注 HTTP Mapping 的端点方法禁止直接返回 `Result` | 响应包装与 `app.result` 指标统计由 `ResultResponseBodyAdvice` 统一处理，避免重复包装或绕过规范 | 无 |
| `syncEventListenersShouldNotDependOnExternalIoClients` | 事务/IO 边界 | 含同步 `@EventListener`（未标 `@Async`）的类禁止依赖 `..app.infra.webhook..`、`..app.infra.mail..`、`..app.infra.storage..`、`java.net.http..`、`org.springframework.web.client..`、`okhttp3..` | 同步监听器运行在发布方事务内同线程执行，严禁直接发起外部网络/远程 IO；需改写 Outbox 或使用 `@TransactionalEventListener(AFTER_COMMIT)` + `@Async` | 无 |
| `orgAdminEndpointsShouldDeclareOrgRbacAnnotationAndNotPreAuthorize` | 安全鉴权 | `online.longlian.app.controller.orgadmin` 下所有端点必须声明 `@RequireOrgPermission` 或 `@RequireOrgOwner`（二者不可同时标注），且类与方法均禁止使用 `@PreAuthorize` | 防止组织管理端接口遗漏组织级权限声明或混用两套鉴权机制（见 [组织 RBAC](org-rbac.md)） | 无 |
| `voIdFieldsShouldSerializeAsString` | 序列化契约 | `online.longlian.app.pojo.vo` 下所有非静态 `id`、`*Id`、`*Ids` 字段必须使用 `String`、`Collection<String>` 或标注 `@JsonLongIdString` | 防止 64 位雪花 ID 以 JSON 数值返回导致前端精度丢失 | 忽略 Lombok `*Builder` 内部类 |
| `singleLetterCamelCaseDtoAndVoFieldsShouldDeclareJsonProperty` | 序列化契约 | `online.longlian.app.pojo.dto` 与 `online.longlian.app.pojo.vo` 下的非 Record 类中，形如 `eTag`、`xAxis`（首字母小写、次字母大写）的非静态字段必须显式标注 `@JsonProperty` 或 `@JsonIgnore` | Lombok 生成的 `getETag()` 会被 Jackson 默认推导为全小写 `etag`，导致前后端字段名失配 | 忽略 `record` 与 `*Builder` 内部类 |
| `ExternalIoInLoopRulesTest#productionLoopsShouldNotInvokeExternalIoWithoutJustification` | 性能/批量 IO | 生产代码循环或 `forEach`/`Stream` 回调内禁止直接或经同类辅助方法调用 Mapper、Redis、HTTP、对象存储远程 IO 或邮件发送 | 防止 N+1 查询与远程 IO 放大拖垮接口延迟或耗尽连接池 | 存量 `LEGACY_ALLOWLIST`（只减不增）或显式标注 `@AllowExternalIoInLoop(reason = "...")` |

### 测试卫生与反刷覆盖率守门规则（`TestHygieneRulesTest`）

| 约束维度 | 检查逻辑 | 守门原因 | 当前棘轮白名单 |
| --- | --- | --- | --- |
| 禁止 `*Coverage*` 拼盘类 | 测试类名不得包含 `Coverage` | 防止跨业务域堆砌凑覆盖率的拼盘文件，确保测试与生产业务类 1:1 可追溯 | `OpenApiCoverageApiTest`（只减不增） |
| 禁止 `@Disabled` 僵尸测试 | 测试类与方法均不得标注 `@Disabled` | 禁止把手工连接外部环境的调试脚本或长期失效测试留在自动化套件中 | 无 |
| 单元测试零容器依赖 | `api/` 与 `mapper/` 之外的测试类禁止标注 `@SpringBootTest` | 保持默认单元测试毫秒级纯内存执行，防止单测混入外部容器依赖 | 无 |
| `api/` 集成测试禁止混写纯内存 Mock | `online.longlian.app.api..` 包下的测试禁止调用 `Mockito.mock(...)` | 防止在启动完整 Spring 容器的 API 测试类里塞入纯内存单测刷覆盖率 | `OpenApiCoverageApiTest`（只减不增） |
| 禁止无断言空壳测试 | 每个 `@Test` / `@ParameterizedTest` 方法（含同类/父类辅助方法调用闭包）必须包含断言或交互验证调用 | 拦截「只调方法刷行覆盖率、不校验任何业务结果」的假测试 | 无 |

---

## 二、CI 自动化门禁矩阵

PR 指向 `main` 或 `release/v1.0.0` 时自动触发以下检查，未全部通过不得合并：

| 门禁 | 配置文件 | 触发条件 | 检查内容 | 失败行为 |
| --- | --- | --- | --- | --- |
| **All Tests / api-test** | `.github/workflows/api-test.yml` | PR / 手动触发 | 在 Docker 环境中执行 `task test-docker`（全量单元测试含 ArchUnit + API 集成测试），导出 `openapi.json` 与 JaCoCo 覆盖率 XML | 阻断合并 |
| **All Tests / openapi-diff** | `.github/workflows/api-test.yml` | PR（依赖 `api-test`） | 使用 `oasdiff` 对比目标分支最新 `openapi-baseline` 制品，生成接口变更清单并执行 `oasdiff breaking --fail-on ERR` | 发现破坏性接口变更时阻断合并 |
| **Blackbox E2E / blackbox-e2e** | `.github/workflows/blackbox-e2e.yml` | PR / 手动触发 | 零配置启动 `devops/docker-compose.e2e.yml` 全栈容器，运行 `devops/e2e/blackbox-e2e.py` 核心业务黑盒验收 | 阻断合并 |
| **DB Migration Rehearsal / rehearsal** | `.github/workflows/db-migration-rehearsal.yml` | 变更 `db/schema.sql`、`db/data-migrations/**`、`db/seed/**`、`db/migrate.sh`、`db/atlas.hcl` 等路径的 PR | 基于最新 `v*.*.*` 发布标签的 schema 与夹具数据，在 MariaDB 10.11 上执行 `./db/migrate.sh prod plan`、首次 `apply`、二次 `apply`（幂等校验）与数据完整性验证 | 阻断合并 |
| **DeepSource（6 项分析器）** | `.deepsource.toml` | PR / 推送 | 运行 `java`（JDK 21）、`sql`、`docker`、`shell`、`secrets` 静态分析，以及基于 `app/target/site/jacoco/jacoco.xml` 的 `test-coverage` 覆盖率检查（排除 `generator/**`、`db/seed/**`、`**/target/**`） | 发现阻断级问题或覆盖率不达标时报告失败，须按分析结果修复或在 PR 说明误报原因 |

---

## 三、新增与演进门禁的约定

1. **宁缺毋滥**：只把「人工 Review 易遗漏、一旦违规会引发线上事故或持续架构腐蚀」的红线固化为门禁，不引入无实际收益的形式规则。
2. **棘轮原则（Ratchet）**：
   - 引入新规则时，如代码库已有历史存量违规，允许在规则中显式列举存量白名单并注明收口条件，立即卡死新增违规；
   - 后续重构触及存量类时同步移除白名单条目，**白名单只减不增**，禁止通过扩大白名单绕过新代码的违规。
3. **规则变更闭环**：
   - 在 `ArchitectureRulesTest` 新增或调整 `@Test` 时，必须提供清晰的 `.because(...)` 或逐项违规提示信息，方便失败时快速定位；
   - 本地运行 `./mvnw test -pl app -Dtest=ArchitectureRulesTest` 确认通过后，同步更新本文档与 [项目规范](standard.md) 中的对应说明。

---

## 四、待按需补齐的候选门禁

以下约束已在 [项目规范](standard.md) 中明确约定，目前尚未写入 `ArchitectureRulesTest`。后续迭代触及对应领域或决定推进治理时，可按棘轮原则择机纳入：

| 候选规则 | 规范依据 | 预期收益 |
| --- | --- | --- |
| `controller` 禁止直接依赖 `pojo.entity.*` 或 `mapper.*` | [AGENTS.md](../AGENTS.md)、[standard.md](standard.md) | 防止实体类直接暴露给外部接口、防止 Controller 绕过业务层直查数据库 |
| `service/` 与 `scheduled/task/` 禁止依赖 `CurrentUserContext` | [standard.md](standard.md) Service #2、定时任务 #4 | 保证业务方法与定时任务的环境无关性，避免依赖 ThreadLocal 导致异步/定时场景失效 |
| `service` 下各业务子包之间禁止循环依赖（`slices()...beFreeOfCycles()`） | [standard.md](standard.md) Service #11 | 防止领域间形成网状耦合，倒逼跨模块协作走事件解耦或上提至 `usecase/` |
| `service/` 与 `usecase/` 禁止直接构造 `LambdaQueryWrapper` / `LambdaUpdateWrapper` | [standard.md](standard.md) Service #17 | 彻底收口数据库查询到 Mapper 层（需待存量残留收敛或先加白名单） |
| `scheduled/task/` 禁止直接调用 `LocalDateTime.now()` | [standard.md](standard.md) 定时任务 #5 | 强制定时任务统一使用入参 `executeTime`，保证手动补跑与时间回放一致 |
