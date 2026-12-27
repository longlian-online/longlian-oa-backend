# 单元测试规范

本规范适用于 `app/src/test/java` 下由默认 `mvn -pl app test` 执行的全部单元测试（涵盖 `usecase/`、`service/`、`infra/`、`common/`、`controller/`、`arch/` 等非外部依赖测试）。

> 依赖真实 MariaDB / Redis 的 API 测试与 Mapper 数据层测试由 `-Papi-test` 执行，遵循 [`docs/api_test_standard.md`](./api_test_standard.md)。

---

## 一、定位与基本原则

1. **零外部依赖、毫秒级反馈**：单元测试严禁使用 `@SpringBootTest`，不连接 MariaDB、Redis、SMTP、COS 等外部服务，不启动 Servlet 容器。
2. **测试行为而非实现细节**：断言聚焦于返回值、抛出的 `AppException`（含 `ResultCode`）以及关键协作副作用（如落库参数、事件发布、锁释放），不把测试绑死在内部私有方法或无关调用次数上。
3. **完全独立与确定性**：每个测试方法独立构造输入与 stub，不共享可变静态状态；禁止使用 `Thread.sleep` 等待时间流逝，时间敏感逻辑通过注入 `Clock` 控制。
4. **禁止把手工调试脚本放进测试目录**：需要连接真实 dev 环境或发真实邮件/初始化数据的脚本，不得以 `@Disabled` + `@SpringBootTest` 的形式提交到 `src/test/`。

---

## 二、目录结构与命名规范

### 2.1 包路径 1:1 对齐

单元测试必须与被测生产类放在**完全相同的包路径**下，便于利用包级可见性直接测试域内 package-private 协作类（如 `OrgFileTreeSupport`、`TaskInstanceMutationSupport`、`ItemTaskFlowInitializer`）：

```text
app/src/test/java/online/longlian/app/
├── arch/          # ArchUnit 架构规则守门测试
├── common/        # 过滤器、拦截器、异常处理、工具类单测
├── controller/    # Controller 层纯逻辑/OpenAPI VO 裁剪单测
├── infra/         # 存储、Outbox、幂等、限流、OTP、锁、邮件、验证码等单测
├── service/       # 单一业务域核心规则、状态机、Handler/Assembler 单测
└── usecase/       # 跨模块编排与聚合视图单测
```

### 2.2 命名规范

| 类别 | 规范 | 示例 |
|---|---|---|
| 测试类 | `{被测类名}Test` | `ProjectServiceTest`、`TaskInstanceQueryHandlerTest`、`UserSummaryResolverTest` |
| 禁止的命名 | 禁止 `*ImplTest`（已去 1:1 空壳接口）、禁止跨领域拼盘 `*CoverageTest` | ~~`ProjectServiceImplTest`~~、~~`ServiceCoverageTest`~~ |
| 测试方法 | `should{行为或结果}When{条件}` 或 `should{场景}{预期结果}` | `shouldThrowNotFoundWhenProjectMissing`、`shouldRejectInvalidStatus` |

- 单个测试文件建议控制在 **400 行以内**；当对应生产类已按子职责拆分（如 Query / Draft / Command 或 Profile / Security / Onboarding），测试文件应同步按被测类拆分，不要堆在门面测试里。

---

## 三、测试写法与技术栈约定

- **测试框架**：JUnit 5（`@Test`、`@ParameterizedTest`、`@Nested`）
- **Mock 框架**：Mockito（`@ExtendWith(MockitoExtension.class)`）
- **断言库**：优先使用 **AssertJ**（`assertThat`、`assertThatThrownBy`）

### 3.1 推荐结构（Arrange - Act - Assert）

```java
@ExtendWith(MockitoExtension.class)
class ProjectServiceTest {

    @Mock
    private ProjectMapper projectMapper;
    @Mock
    private PlanningAccessPolicy accessPolicy;

    private ProjectService service;

    @BeforeEach
    void setUp() {
        service = new ProjectService(projectMapper, accessPolicy);
    }

    @Test
    void shouldThrowWhenProjectNotFound() {
        when(projectMapper.selectById(1L)).thenReturn(null);

        assertThatThrownBy(() -> service.getDetail(10L, 1L, 100L))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.PROJECT_NOT_FOUND.getCode());
    }
}
```

### 3.2 分层测试重点

| 层级 | 重点覆盖内容 | Mock 边界 |
|---|---|---|
| **`usecase/`** | 跨模块编排顺序、聚合组装逻辑、边界空集与异常传播 | Mock 下层 `service/`、`infra/` 与只读 `mapper/` |
| **`service/`** | 业务规则、状态机合法/非法流转、权限策略、并发冲突分支、异常码 | Mock `mapper/`、`infra/` 与跨领域协作者；同域纯计算/Assembler 优先用真实对象 |
| **`infra/`** | 协议/参数边界、失败降级、重试与跳过语义、签名与过期计算 | Mock 外部 SDK 客户端（如 COS/Redis/Mail），本地文件使用 `@TempDir` |
| **`common/`** | 参数校验、异常处理映射、响应包装、工具类边界与空值处理 | 尽量无 Mock，优先直接实例化测试 |
| **`arch/`** | `usecase → service → infra` 单向依赖、禁止 `ServiceImpl`/`IService`、禁止业务层拼 Wrapper 等 | ArchUnit 静态扫描字节码 |

### 3.3 参数化测试

对多组同类边界输入（如非法状态枚举、非法 URL、非法分页参数、权限矩阵），优先使用 `@ParameterizedTest`（`@ValueSource` / `@EnumSource` / `@MethodSource`），避免复制粘贴多个结构相同的 `@Test` 方法。

---

## 四、禁止与谨慎项

1. **禁止无意义的 `lenient()`**：Mockito 默认开启严格 stubbing（`Strictness.STRICT_STUBS`），未使用的 stub 往往意味着测试准备了多余前置或逻辑未走到预期分支；仅在明确共享的通用脚手架中才允许使用 `lenient()`。
2. **禁止滥用 `ReflectionTestUtils` / 反射改私有字段**：优先通过构造器注入（如 `Clock`、配置参数、协作者）提高可测性；仅在框架字段（如 `@Value` 无法构造注入的遗留场景）确实无法避免时使用。
3. **禁止对异常文案做脆弱全等断言**：校验业务异常优先断言 `ResultCode`（`AppException#getCode()`），仅当错误文案本身是契约要求时才断言关键语义。
4. **禁止为刷覆盖率编写无断言或冗余防御测试**：
   - 每个测试方法必须有明确断言（返回值、状态变化、异常或关键交互）；验证「合法输入不抛异常」时必须显式书写 `assertThatCode(...).doesNotThrowAnyException()`，否则将被 `TestHygieneRulesTest` 判定为空壳测试并阻断构建。
   - 补齐覆盖率时，先判断未覆盖分支是否为真实业务场景：若是真实业务边界，补在被测类同包的 `{被测类名}Test.java` 中（严禁新建 `*CoverageTest.java`）；若是上游已校验、生产流量不可能触发的防御性死代码（违反 `AGENTS.md`「Service 层不做重复非空判断与防御性编码」），**应直接删除冗余生产分支**，禁止为伺候死代码硬造 `null` 入参单测。
   - 严禁为无业务分支的纯透传 Controller、Getter/Setter、Lombok Builder 编写凑数单测。
5. **谨慎使用 `mockStatic`**：静态方法难以测试时，优先考虑将其提取为可注入的协作对象或策略接口，减少 `Mockito.mockStatic` 的引入。

---

## 五、本地运行

```bash
# 运行全部单元测试（零外部依赖）
./mvnw -pl app test

# 运行单个测试类或方法
./mvnw -pl app test -Dtest=ProjectServiceTest
./mvnw -pl app test -Dtest=ProjectServiceTest#shouldThrowWhenProjectNotFound
```

---

## 六、参考文档

- [API 与数据层测试规范](./api_test_standard.md)
- [编码规范](./standard.md)
- [目录结构说明](./structure.md)
