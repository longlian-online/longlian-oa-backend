# API 与数据层测试规范

本规范适用于由 `-Papi-test` profile 执行的集成测试，包含两类测试：
1. **API 集成测试（`api/`）**：启动真实 Spring Boot + MariaDB + Redis，验证 HTTP 路由、参数校验、认证鉴权、事务提交、响应包装与核心业务主链路。
2. **Mapper 数据层测试（`mapper/`）**：针对含复杂 `default` 方法、XML 动态 SQL、Keyset 游标分页、软删除过滤与条件更新的 Mapper，在真实 MariaDB 上验证持久化语义。

> 纯内存单元测试遵循 [`docs/unit_test.md`](./unit_test.md)。

---

## 一、目录结构与命名规范

### 1.1 包结构

```text
app/src/test/java/online/longlian/app/
├── api/
│   ├── BaseApiTest.java           # API 测试统一基类
│   ├── fixture/                   # 领域测试数据构造器（Org / Project / Workflow 等）
│   ├── util/                      # 数据库初始化与清理工具（DatabaseCleanupUtil）
│   ├── app/                       # 用户端接口测试（/app/**）
│   ├── orgadmin/                  # 组织管理端接口测试（/org-admin/**）
│   ├── admin/                     # 平台管理端接口测试（/admin/**）
│   ├── common/                    # 通用能力接口测试（文件、验证码、CORS、系统信息等）
│   ├── open/                      # OpenAPI 接口测试（/open/**）
│   └── mcp/                       # MCP 端点测试
└── mapper/                        # 复杂 Mapper 数据层测试（归入 -Papi-test 执行）
```

### 1.2 命名规范

| 类型 | 命名规则 | 示例 |
|---|---|---|
| API 测试类 | `{功能}ApiTest` | `AdminSessionApiTest`、`ProjectApiTest`、`TaskClaimApiTest` |
| Mapper 测试类 | `{Mapper名}Test` | `TaskInstanceMapperTest`、`ProjectMapperTest` |
| 测试方法 | `should{场景}{预期结果}` | `shouldLoginSuccessfully`、`shouldFailWithWrongPassword` |
| 领域造数方法 | 封装于 `api/fixture/`，如 `create{实体}` | `createProject(...)`、`createTaskInstance(...)` |

- 禁止在 `api/` 下新增非端别零散目录（如 `api/session/`、`api/notification/`），会话与通知类用户端测试统一归入 `api/app/`。
- **字节码硬门禁（`TestHygieneRulesTest`）**：禁止在 `api/` 下放置调用 `Mockito.mock(...)` 的纯内存单元测试，禁止新建任何 `*Coverage*` 拼盘测试类，禁止提交 `@Disabled` 测试或无断言空壳方法。
- 单个 API 测试类建议控制在 **400–500 行以内**；接口较多的模块按业务子场景拆分（如 `TaskClaimApiTest`、`TaskAssignApiTest`、`TaskOwnerReviewApiTest`）。

---

## 二、Spring Context 复用原则（关键）

API 测试启动完整 Spring Boot 容器，**Spring Context 缓存命中率直接决定 CI 总耗时**。

1. **默认复用 `BaseApiTest` 单一上下文**：常规 API 测试直接 `extends BaseApiTest`，不额外添加 `@TestPropertySource`、`@MockitoBean`、`@MockitoSpyBean` 或 `@DirtiesContext`。
2. **禁止在 `@TestPropertySource` 中使用 `${random.uuid}`**：随机属性会强制每个测试类新起一套 Spring 上下文与连接池；临时目录应使用固定路径并在 `@BeforeEach` 中清理。
3. **禁止使用已弃用的 `@MockBean` / `@SpyBean`**：确需替换或监控 Bean 时，统一使用 Spring Boot 3.4+ 的 `@MockitoBean` / `@MockitoSpyBean`，并优先评估是否应下沉到单元测试完成，避免为单个异常分支多起一个 Spring 上下文。
4. **共享特定配置**：多类测试需要相同配置覆盖（如 COS + CDN 签名）时，抽取为公共基类或组合注解，确保它们共享同一个 Spring Context。

---

## 三、测试隔离与数据准备

### 3.1 全状态隔离（MariaDB + Redis）

- 每个测试方法完全独立，禁止在测试方法之间共享静态变量（如 `private static String sharedToken`）或依赖执行顺序。
- `BaseApiTest` 在 `@BeforeEach` 中统一完成：
  1. 清理 MariaDB 中实际有数据的表；
  2. 清理测试专用 Redis 库（`database: 9`），防止限流、幂等、RefreshSession、令牌吊销缓存跨用例串味。

### 3.2 ID 生成与基础数据

- 优先使用 `BaseApiTest` 提供的递增序列（`AtomicLong`）或显式局部唯一 ID，**不再维护全局静态 ID 号段表**，禁止使用 `System.currentTimeMillis()` 作为主键。
- 基础用户/组织/管理员/OTP 数据使用 `BaseApiTest` 提供的辅助方法：
  - `createAdmin(id, username, password, role)` / `createRootAdmin()` / `createNormalAdmin()`
  - `createTestUser(userId, username, password, email)`
  - `createOrganization(orgId, name)` / `createOrganizationMember(id, orgId, userId, orgRole)`
  - `createUserWithOrganization(...)`
  - 测试用户密码默认统一使用 `123456`（测试密码校验规则时除外）。

### 3.3 领域 Fixture 优先于裸 SQL

- 构造企划类型、企划、原子任务、任务模板、项目、工作流、任务实例等高频领域数据时，优先复用 `api/fixture/` 中的领域 Fixture，避免在业务测试类里直接复制大段 `jdbcTemplate.update("INSERT INTO ...")`。
- 确需针对某条用例微调数据库状态（如模拟历史脏数据或过期时间）时，可在 Fixture 创建后再做定向 `UPDATE`。

---

## 四、认证与请求规范

### 4.1 认证与组织上下文

| 方法 | 用途 |
|---|---|
| `loginAs(username, password)` | 用户端登录并返回 JWT |
| `adminLoginAs(username, password)` | 管理端登录并返回 JWT |
| `request()` | 无认证 JSON 请求 |
| `userRequest(token)` | 仅带 `Authorization`，不带 `X-Org-Id`（用户级接口） |
| `authRequest(token)` / `authRequest(token, orgId)` | 带 `Authorization` 与 `X-Org-Id`（组织域接口） |

### 4.2 请求体构造

使用 `Map.of(...)`（或字段超过 10 个时用 `LinkedHashMap` / 专用 DTO）构造简洁请求体，禁止使用匿名双大括号初始化（`new HashMap<>() {{ ... }}`）。

---

## 五、断言规范

### 5.1 统一响应约定

业务 Controller、认证和业务授权处理产生的失败统一返回 **HTTP 200**，具体业务结果由 `Result.code` 表达。CORS 拒绝、HTTP 防火墙、容器解析、反向代理、连接错误等协议或基础设施失败不适用这一约定。

### 5.2 推荐断言模式

统一使用 `ResultCode` 枚举（或 `BaseApiTest` 的 `assertSuccess` / `assertError` 辅助方法）：

| 场景 | 断言写法 |
|---|---|
| 成功响应 | `statusCode(200)` + `body("code", equalTo(ResultCode.SUCCESS.getCode()))` + 核心业务字段校验 |
| 业务失败 | `statusCode(200)` + `body("code", equalTo(ResultCode.XXX.getCode()))` |
| 未认证 | `statusCode(200)` + `body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()))` |
| 权限不足 | `statusCode(200)` + `body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()))` |
| 参数校验失败 | `statusCode(200)` + `body("code", equalTo(ResultCode.PARAM_ERROR.getCode()))` |

### 5.3 断言禁止项

1. **禁止魔法数字**：禁止写 `body("code", equalTo(0))` 或 `body("code", equalTo(3))`，必须使用 `ResultCode.XXX.getCode()`。
2. **禁止硬编码描述性文案**：禁止 `body("msg", equalTo("操作成功"))` 等脆弱文案断言；错误码已准确表达业务语义。
3. **禁止只断言状态码**：不能只写 `statusCode(200)` 而不校验 `code` 与关键 `data` 字段（或数据库落库结果）。

---

## 六、场景覆盖要求

每个新增或修改的接口模块应覆盖以下核心维度：

| 维度 | 说明 |
|---|---|
| 成功路径 | 正常参数调用成功，并校验关键返回字段或持久化副作用 |
| 认证边界 | 无 Token / 无效 Token / 已吊销 Token 访问受保护接口 |
| 授权与隔离 | 跨组织越权、角色不足（如普通成员操作管理员/负责人接口） |
| 参数校验 | 必填缺失、格式非法、长度或范围越界 |
| 业务规则与边界 | 目标不存在、状态机非法流转、空列表、分页边界、并发/幂等（如适用） |

---

## 七、测试类模板

```java
package online.longlian.app.api.admin;

import io.restassured.response.Response;
import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.result.ResultCode;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;

class XxxApiTest extends BaseApiTest {

    @Test
    void shouldDoSomethingSuccessfully() {
        String token = createRootAdmin();

        Response response = authRequest(token)
                .body(Map.of("key", "value"))
                .post("/admin/xxx/");

        response.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.id", notNullValue());
    }

    @Test
    void shouldFailWithoutAuth() {
        Response response = request()
                .body(Map.of("key", "value"))
                .post("/admin/xxx/");

        response.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));
    }

    @Test
    void shouldFailWithUnauthorizedOperation() {
        String token = createNormalAdmin();

        Response response = authRequest(token)
                .body(Map.of("key", "value"))
                .post("/admin/xxx/");

        response.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));
    }

    @Test
    void shouldFailWithInvalidParams() {
        String token = createRootAdmin();

        Response response = authRequest(token)
                .body(Map.of("key", ""))
                .post("/admin/xxx/");

        response.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }
}
```

---

## 八、并发与幂等专项测试规范

涉及以下 4 类高风险逻辑时，除常规 API 测试外，必须在 `src/test/java/online/longlian/app/api/concurrency/` 或对应模块补充多线程并发测试：

1. **分布式锁与加锁顺序**：如任务接取、分配、退出企划的锁竞争。
2. **状态机互斥流转**：如并发提交与撤回、并发审批通过与驳回。
3. **幂等防重**：如开放接口同 `X-Idempotency-Key` 并发写请求。
4. **唯一资源或名额抢占**：如并发接取同一任务槽位或重复入组申请。

编写要求：
- 使用 `CountDownLatch` / `CyclicBarrier` + `ExecutorService` 构造 8~16 并发同步起跑，并显式设置超时时间（防止死锁无限挂起）。
- 断言必须同时覆盖：无 HTTP 5xx 错误、成功次数与业务失败次数符合预期、数据库最终落库记录无重复或脏写。

---

## 九、本地与 CI 运行

```bash
# 使用 Docker 一键运行全部单元测试 + API/Mapper 测试（与 CI 一致）
task test-docker

# 仅在已启动测试 MariaDB/Redis 的环境中运行 API/Mapper 测试
./mvnw -pl app test -Papi-test
./mvnw -pl app test -Papi-test -Dtest=ProjectApiTest
```

---

## 十、相关文档

- [单元测试规范](./unit_test.md)
- [编码规范](./standard.md)
- [目录结构说明](./structure.md)
