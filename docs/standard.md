# 项目规范

## 命名
对象、方法、文件等命名，可以写的详细，可读性优先

## 注释
1. 不在没有理由的前提下移除注释

## 最小实现决策梯

处理需求前，先完整理解需求与受影响代码路径；然后按顺序停在第一个满足条件的层级：

1. 需求是否真的需要新增实现？不需要则明确说明并不实现。
2. 项目中是否已有可复用的能力、模式或基础设施？优先复用。
3. JDK / Spring / MyBatis Plus 等已使用的标准能力是否已经覆盖？优先使用。
4. 运行平台或浏览器原生能力是否覆盖？优先使用。
5. 已安装依赖是否覆盖？优先使用，不新增依赖。
6. 是否能以直接、清晰的一小段代码实现？
7. 仅在上述方式都不成立时，新增最小且完整的实现。

## 包组织与子包拆分

1. **内核稳定，扩展下沉**：父包只保留模块的对外入口、主流程编排与抽象契约；随业务线性增长的同构实现（如多策略、多渠道、多处理器实现）下沉至子包，避免大量同质文件淹没核心入口。
2. **按业务或扩展维度分包，不按技术词缀套娃**：按领域子能力或扩展点划分子包，保持语义自明；禁止无意义的 `impl/`、单实现接口包或过细的纯技术词缀目录。
3. **按需拆分，控制深度**：默认扁平平铺，仅当某类同构文件数量明显膨胀（如 5 个及以上）或职责边界需要独立隔离时再下沉一层子包；模块内部通常不超过两层包深度。
4. **以包边界约束可见性**：父包仅向外部或子包暴露必要的抽象契约与入口类，其余协作组件尽量收窄为包级私有；子包内的共享辅助逻辑与基类同样限制在子包内部可见。
5. **配套 `package-info.java` 声明边界**：拆分后在父包或子包的 `package-info.java` 中明确对外入口与内部实现边界，并配合架构测试防止跨包非法依赖。

## Controller
1. 只做 DTO 的校验，BO 组装和 VO 的返回
2. 用户会话信息应该在 Controller 层取出并传入Service（对应 Service #2）
3. 接口按端别分开。用户端 Controller 不暴露、不转发组织管理端或平台管理端接口；组织管理端 Controller 不暴露、不转发平台管理端接口。用户端需要同类数据时，在用户端增加独立接口，只返回该端需要的字段，不复用管理端入口。调用方拥有更高角色，或服务端会拒绝越权，都不能代替这一区分。

## Service 

1. Service 层入参和出参须使用 BO 类，入参：XXXXParamsBO,出参：XXXXResultBO
2. Service 层方法应保持环境无关性。凡涉及用户会话信息（如 userId、orgId），应通过方法参数显式传递，严禁在 Service 内部直接访问 ThreadLocal 或 Session 上下文。此举旨在确保业务逻辑在 Controller、定时任务 (Cron)、消息处理 (MQ) 及单元测试 等多场景下的高度可复用性。
3. 以 MariaDB 作为唯一可靠数据源。Redis 仅用于会话、令牌撤销等热点凭证类数据，查询时优先走 Redis，一旦缓存查询异常、超时或宕机则自动降级直查 MariaDB，保证业务不受缓存故障影响；业务数据一律直查 MariaDB，不引入通用查询缓存。
4. 依赖事务提交后执行的缓存失效、通知发送等操作，调用链已明确保证事务同步时应直接注册 `afterCommit` 回调；禁止增加“无事务则立即执行”的兜底分支。缺少事务属于调用约束被破坏，应快速失败，避免产生与正常路径不同的提交、回滚语义。
5. 仅当组件的明确职责包含“既可加入现有事务，也可独立调用”时，才允许处理无事务场景；此时必须显式建立事务并测试两种调用路径。
6. 复用的数据库行锁方法必须使用 `Propagation.MANDATORY` 参与调用方事务，锁覆盖后续业务写入直到提交或回滚；禁止用独立事务提前释放锁。多行加锁先去重，使用主键排序的批量查询，空集合不执行锁查询；SQL 排序不保证数据库获取锁的顺序，仍需核查执行计划及其他写入路径的锁顺序。
7. Service 只负责本业务领域，可以编排其他 Service，不接管其他模块的数据操作和业务规则。
8. 需要其他模块的数据或规则时，调用该模块的 Service。尚未提供所需能力时，在归属模块增加表达业务意图的方法，不在调用方注入对方 Mapper 并自行实现。不为暴露底层 SQL 而增加没有业务含义的方法。
9. Service 只直接使用本领域的 Mapper。边界按数据和业务规则的归属判断，不以 Mapper 的包路径为准。确需跨模块使用 Mapper 时说明原因，并评估封装、耦合和后续维护成本。
10. 校验、状态流转和关联数据处理由所属模块负责。调用方不复制或重新组织对方已有规则；多处复用的能力由所属模块统一提供。
11. 跨模块流程中，调用方负责编排、状态跟踪和结果处理，各模块负责自己的数据和规则。按实际需要处理事务边界、幂等、异常和失败补偿。不为消除 Mapper 依赖引入 Service 循环依赖。
12. **轻量三层单向依赖（`usecase / service / infra`）**：
    - `infra/` 存放纯技术基础设施（存储、Outbox、幂等、限流、分布式锁、验证码、邮件、OTP、审计等），**零业务依赖**，供上层复用。
    - `service/` 存放单一业务域的核心规则与不变量（状态机、校验、本域读写），按业务域组织，不按端别（`app` / `orgadmin` / `open`）拆分同名类，**禁止反向依赖 `usecase/`**。
    - `usecase/` 存放跨模块编排与页面级聚合查询（如组织文件树、任务广场、工坊、待办、删除审核、通知来源解析），不含端别概念，只能向下依赖 `service/`、`infra/` 与只读 Mapper。简单 CRUD 允许 `Controller → service/` 直达，不为形式在 `usecase/` 增加透传类。
    - 跨模块副作用（如任务删除联动清理预设、任务提交联动统计与通知）优先通过 Spring `ApplicationEvent` 解耦，避免底层 `service/` 之间产生交叉依赖；非必要不做强一致副流程（见第 19 条）。
13. **接口最小化、包级封装与 `package-info.java`**：仅当组件存在真实多实现或策略扩展点时定义接口（如 `StorageService`、`OTPStrategyService`、`NotificationService`、`OutboxHandler`）；单一实现的业务类直接定义为具体类放在域根目录，不新建 1:1 空壳接口与 `impl/` 子包。域内专属辅助类（Assembler、QueryBuilder、Handler、Support、Planner 等）统一使用包级可见（package-private）放在同包内，防止被跨域直接引用；多文件域（≥ 2 个文件）在包根维护极简 `package-info.java`，用一句职责说明加 `{@link ...}` 列出对外入口类。
14. **按内聚职责拆分，禁止机械拆文件**：单类超过约 300 行或承担多种正交生命周期时，按业务子职责或读写分离（如 Query / Draft / Command）拆分为独立类；200 行以内的简单业务域直接单类完成，不为凑齐 `Assembler` / `QueryBuilder` / `Handler` 后缀而机械拆包。
15. **横切能力统一复用**：高频横切逻辑统一收敛到共享支撑组件，禁止在各业务类或 Assembler 中重复拼装：
    - 企划/项目/任务权限与可见性判定：复用 `service/project/PlanningAccessPolicy`
    - 用户摘要与 64×64 头像批量解析：复用 `service/user/UserSummaryResolver`（返回 `pojo/bo/common/UserSummaryBO`）
    - 分页结果映射：复用 `common/util/PageResults`
    - 任务实例只读详情/流/提交版本聚合：复用 `service/workflow/task/TaskInstanceReadSupport`
16. **写边界严格，读聚合务实，端别裁剪留在 Controller**：写操作必须经由该表所属领域的 `service/` 完成；`controller/open/` 等入口层直接调用 `usecase/` 或 `service/` 并在同包内（必要时配合 package-private Assembler）完成响应字段裁剪，不在 `usecase/` 或 `service/` 中为端别新建透传服务。`usecase/` 下的复杂跨表只读聚合视图允许直接调用对应 Mapper 的语义化只读方法，不为避开 Mapper 在底层 `service/` 堆砌无业务含义的透传方法。
17. **禁止继承 MyBatis Plus `ServiceImpl` / `IService`**：严禁使用 `com.baomidou.mybatisplus.extension.service.impl.ServiceImpl` 或 `IService`；业务层不得暴露底层通用 CRUD，也不得直接构造 `LambdaQueryWrapper` / `LambdaUpdateWrapper` 执行数据库操作。所有数据库读写均须封装在 Mapper 层，由业务层调用具有明确业务语义的 Mapper 方法（存量业务代码中少量残留的 `LambdaQueryWrapper` 在触及对应模块时顺手收敛至 Mapper 层，不在无关 PR 中大范围改动）。
18. **`pojo/bo/` 按业务域组织与 XML 同步**：BO 随 `service/` / `usecase/` 按业务域分包存放，DTO 与 VO 仍按端别存放在 `pojo/dto/<端别>/`、`pojo/vo/<端别>/`；移动或重命名 BO 时须同步检查 `app/src/main/resources/mapper/*.xml` 中的 `resultType` 全限定名。
19. **领域事件消费者的主副流程隔离、事务与外部 IO 边界**：
    - **非必要不做强一致副流程（默认异步隔离）**：凡是可容忍最终一致、失败不应阻断或回滚核心主流程的副流程（如清理孤儿配置、刷新缓存、统计、非关键通知等），优先使用 `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` 配合 `@Async` 在主事务提交后异步执行，并在监听器内部捕获异常记录日志，避免额外逻辑拖慢或拖垮核心业务流程。
    - **仅在确有强一致需求时使用同步 `@EventListener`**：`@EventListener` 默认在发布方**同线程、同事务**内同步执行，只用于必须与主事务同成同败的本地数据库写入（例如强一致业务约束，或需要保证事件不丢时在同步监听器中仅落库 `outbox_message`，由 `OutboxDispatcher` 在事务提交后异步投递）。
    - **同步监听器严禁外部 IO**：**严禁在同步 `@EventListener`（未标 `@Async`）中发起任何外部网络或远程 IO 调用**（如 HTTP 请求、Webhook 投递、发邮件、远程对象存储读写等），防止拖慢接口响应、拉长数据库事务或造成回滚不一致。
20. **禁止在循环内操作外部资源（默认批量处理）**：
    - **默认禁止**：无特殊理由，严禁在 `for` / `while` / `do-while` 以及 `forEach` / `Stream` 迭代回调中逐条访问外部资源，包括但不限于数据库（Mapper / `JdbcTemplate`）、HTTP/Webhook 请求、Redis、对象存储远程 IO（`COSClient` / `StorageService` 的上传校验与删除等）及邮件发送。
    - **批量优先**：查询改用 `IN` 批量拉取后在内存按 ID 组装；写入改用批量 `INSERT` / 批量 `UPDATE`（如批内按业务类型分组后执行单条 `WHERE id IN (...)`）；Redis 改用 `multiGet` / `multiSet` / `delete(Collection)` 或 pipeline；需要分页防 OOM 时采用外层游标分批 + 批内批量操作。
    - **显式豁免**：确有特殊理由无法合并为批量调用的（如游标分页分批扫描、有限次冲突重试、第三方 SDK 不支持批量接口），必须在方法上显式标注 `@AllowExternalIoInLoop(reason = "具体原因")`，禁止留空或静默违规。
    - **自动化门禁与存量收敛**：该约束由 `ExternalIoInLoopRulesTest` 字节码门禁在 `mvn test` 与 CI 中强制守门（覆盖直接循环、同类私有方法间接调用与 `forEach`/`Stream` 回调）；存量历史方法登记在门禁基线白名单中，遵循**只减不增**原则，触及对应模块时顺手改为批量操作并移出白名单。

## Mapper
1. 所有数据库操作（查询、插入、更新、删除、计数、分页）必须在 Mapper 层实现，由 Service 层调用；Mapper 继承 MyBatis Plus 的 `BaseMapper<Entity>`，通过具有明确业务语义的方法对外提供数据访问能力。
2. 常规筛选、排序、分页、计数和条件更新，优先在 Mapper 接口的 `default` 方法中使用 `LambdaQueryWrapper` / `LambdaUpdateWrapper` 调用 `BaseMapper` 实现，通过实体方法引用指定字段以保证类型安全，不得另写 SQL 注解或 XML。
3. 仅当 `LambdaQueryWrapper` 无法清晰表达所需 SQL，或有明确的性能需求时，才允许在 Mapper 中使用 SQL 注解或 XML，例如复杂多表关联、窗口函数或数据库特有语法。不得为绕过此规范而改用字符串拼接、`apply` 或 `last` 堆砌复杂 SQL。
4. 使用 SQL 注解或 XML 时，应在对应 Mapper 方法或 SQL 附近说明不能使用 `LambdaQueryWrapper` 的原因；参数必须使用绑定参数（如 `#{param}`），禁止拼接外部输入或使用 `${}` 直接替换外部输入。

## 关联查询

结合本项目单体 MariaDB + MyBatis Plus（业务数据直查 MariaDB、不引入通用查询缓存、无外键约束、普遍使用 `deleted_at` 软删除）的现状，关联查询遵循以下选型与编码规范；标注 **P0** 的条款为 Code Review 红线，存量代码在触及对应模块时顺手收敛，增量代码必须遵守。

### 选型原则

默认优先采用**分步查询（先查主实体/关联 ID，再批量 `IN` 查询关联实体）**，仅在数据库能显著降低复杂度、保证正确性或避免全量拉取时使用 XML `JOIN`：

| 场景特征 | 推荐方案 | 核心原因 |
| --- | --- | --- |
| 常规详情 / 列表组装（无跨表过滤、排序、分页） | 分步查询 + 批量 `IN` | 契合 Mapper `default` + `LambdaQueryWrapper` 免写 XML、逻辑线性、避免跨领域 Mapper 耦合 |
| 跨业务域数据拼装（`usecase/` 聚合视图） | 分步查询 + 调用所属域 `Service` / 批量解析器 | 保持单领域边界清晰，复用已有业务规则与摘要组装 |
| 需要按关联表字段过滤、排序或分页 | XML 显式 `JOIN` | 内存过滤/分页会导致全量加载与性能退化，必须下推到 MariaDB |
| 关联关系强绑定业务字段（如成员角色、状态、有效期）且需连带筛选 | XML 显式 `JOIN` | 减少应用层多表 `Map` 合并样板代码，语义更直接 |
| 报表统计 / 聚合查询（`COUNT`、`SUM`、`GROUP BY`） | XML 显式 `JOIN` | 聚合计算由数据库引擎完成，避免拉取明细到应用层计算 |
| 仅按关联表判断“是否存在”且不需要返回从表字段 | `EXISTS` 子查询 | 比 `JOIN + DISTINCT` 更清晰，天然避免一对多行膨胀 |

> 说明：同库、固定 1:1 / N:1 的简单两表只读聚合若拆步会导致多路串行 RTT 膨胀，可按简洁性直接使用 XML `JOIN`，不必机械拆步。

### 分步查询（批量 `IN`）规范

1. **空集合短路、去重与过滤无效 ID（P0）**：发起批量 `IN` 查询前，必须过滤 `null` / 非法 ID、去重，并在空集合时直接短路返回，严禁执行 `WHERE id IN ()`。同一调用链只在一个明确边界短路（通用解析器如 `UserSummaryResolver#resolveByIds` 在入口短路；业务内聚的 Mapper 方法由调用方在发起前短路），避免在调用方和 Mapper 两层重复堆砌测不到的死分支。
2. **控制 `IN` 列表规模**：单次 `IN (...)` 参数数量建议不超过 200～500 个。ID 数量不受控时（如大组织全量、导出），强制分批（Chunking）查询并在内存合并；需要分页时，先对主表或关联表分页，再按当前页 ID 批量 `IN` 查详情。
3. **按需投影，避免大字段随批量查询扫出**：批量查询关联表时，优先在 Mapper `default` 方法中使用 `LambdaQueryWrapper#select(...)` 指定必要列，或复用基础实体的轻量 Summary 投影，避免把大 JSON（如 `metadata`）、富文本或敏感无关列一并扫出。
4. **统一 `Map` 组装与缺项兜底（P0）**：严禁嵌套循环做 `O(N^2)` 匹配，统一先转为 `Map<Id, T>` 再按主列表顺序回填（同时保留原始排序）。因本库禁止外键且普遍存在 `deleted_at` 软删除、分步查询不具备跨查询快照一致性，回填时必须显式处理 `map.get(id) == null` 的兜底，严禁直接链式解引用。
5. **复用横切批量解析器**：高频基础实体统一复用已有横切能力（如 `UserSummaryResolver`、`ResourceService#getResourceReadUrls`、`TaskInstanceReadSupport`），禁止在各 `Service` / `UseCase` / `Assembler` 中重复粘贴“提 ID → 判空去重 → 批量查 → 转 Map → 回填”模板代码。

### `JOIN` 与 XML 动态 SQL 规范

1. **禁止动态拼接表结构与“万能 SQL”（P0）**：禁止用 `<if>` 动态决定是否 `JOIN` 某张表、动态表名或把多套互斥查询塞进同一条 SQL。不同连接需求拆分为独立、命名清晰的 Mapper XML 方法，并按「Mapper」第 4 条注释不能使用 `LambdaQueryWrapper` 的原因；参数一律使用 `#{}`，禁止 `${}`。
2. **显式连接类型、短别名与软删除条件位置（P0）**：必须显式写出 `INNER JOIN` 或 `LEFT JOIN`，禁止隐式连接（`FROM a, b WHERE a.id = b.a_id`）。多表查询必须使用简短语义别名（如 `ti`、`n`、`p`、`pt`），`SELECT`、`ON`、`WHERE`、`ORDER BY` 所有字段均须带表别名前缀。`LEFT JOIN` 从表的软删除条件（`deleted_at IS NULL`）与过滤条件**必须写在 `ON` 子句中**，严禁写进 `WHERE`（否则会静默退化为 `INNER JOIN`）。
3. **防范一对多 / 多对多数据膨胀**：明确主表粒度；主表 `JOIN` 一对多从表时必须确认是否导致主表行重复或分页错页。优先采用“先分页主表（或延迟关联）再补详情”，仅判断存在性时使用 `EXISTS`。
4. **索引与列定义对齐（P0）**：所有 `JOIN` 的 `ON` 连接键、高频 `WHERE` 过滤字段及 `ORDER BY` 排序字段必须有对应索引，且关联字段的类型、字符集与排序规则必须完全一致，防止隐式转换导致索引失效。

### Code Review 检查清单

涉及关联查询的代码提交或审查时，按以下 5 项核对：

1. **是否下推**：存在跨表 `WHERE` / `ORDER BY` / `LIMIT` 或聚合计算时，是否使用 XML `JOIN`（或 `EXISTS`），而非全量拉回内存处理？
2. **有无 N+1**：是否存在循环内单条查库（分步查询必须是批量 `IN`，而非逐条查）？
3. **`IN` 是否安全有上限**：批量 `IN` 前是否已过滤无效 ID、去重并做空集合短路？ID 数量不可控时是否做了分页或分批？
4. **`JOIN` 是否静态且软删位置正确**：是否无动态拼接 `JOIN`、显式声明 `INNER/LEFT JOIN`、无大表 `SELECT *`、`LEFT JOIN` 从表的 `deleted_at IS NULL` 是否写在 `ON` 中？
5. **归属与兜底是否清晰**：是否复用已有横切批量解析器（而非散落粘贴组装代码），且对 `map.get(id) == null` 做了显式兜底？

## 数据库变更

1. 数据库使用 Atlas 声明式管理，`db/schema.sql` 是数据库结构的唯一真实来源。
2. 修改数据库结构时，直接修改 `db/schema.sql` 中对应的现有表定义，使其表达目标状态。
3. 禁止维护第二份目标结构或版本式结构迁移链。历史数据转换使用 `db/data-migrations/*.sql`，统一在 Atlas 结构同步后执行，并按文件名记录成功状态；数据文件不编写 DDL，表结构只维护在 `schema.sql` 中。
4. 开发环境使用 `./db/migrate.sh dev plan` 预览变更，再使用 `./db/migrate.sh dev apply` 同步数据库；生产环境必须先审核 `./db/migrate.sh prod plan` 的结果。
5. 所有环境均不自动删除字段，生产环境还保护其他已有对象的删除。旧字段保留供数据转换使用，清理须作为单独、经审核的运维操作执行。
6. 数据迁移文件名是全局唯一、区分大小写的执行标识。已成功执行的文件不得修改或改名，后续修正必须新增文件。文件不得自行提交事务或写执行记录，数据修改与成功记录由通用执行器一起提交。
7. 禁止使用外键约束，`schema.sql` 不定义 `FOREIGN KEY`；引用完整性由应用层维护：写入前校验被引用对象存在且状态合法，删除被引用对象时由业务代码决定拒绝还是级联处理，并发冲突以唯一索引兜底。

## 定时任务
1. 任务须实现 `ScheduledTask` 接口，通过 `getDefinition()` 返回任务定义
2. 任务定义通过 `ScheduledTaskDefinitionBO` 构造方法创建，包含：taskName（唯一标识）、description（必填的任务描述，建议用中文写清任务用途）、cronExpression（Spring 6 字段格式；仅手动触发时可为 null）、enabled；构造方法校验字段，调度引擎校验任务标识唯一性
3. 所有任务执行记录自动写入 `scheduled_task_log` 表，可通过 `admin/ScheduledTaskController` 手动触发任务
4. 定时任务应保持环境无关性 —— 业务逻辑中涉及用户会话信息（如 userId、orgId），须通过 `execute(LocalDateTime executeTime)` 方法参数传递，禁止在任务内部直接访问 ThreadLocal
5. 明确禁止在任务中获取当前时间，必须使用入参传递的 executeTime 作为当前时间(事实上定时任务传递的 executeTime 也确实是当前时间)，因为手动调用接口时可以传递任意的执行时间
6. 定时任务尽量保证幂等
