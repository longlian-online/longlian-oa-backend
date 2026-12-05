package online.longlian.app.api;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.restassured.RestAssured;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.response.ValidatableResponse;
import io.restassured.specification.RequestSpecification;
import lombok.extern.slf4j.Slf4j;
import online.longlian.app.api.fixture.ProjectFixture;
import online.longlian.app.api.fixture.WorkflowFixture;
import online.longlian.app.api.util.DatabaseCleanupUtil;
import online.longlian.app.common.interceptor.OrganizationScopeInterceptor;
import online.longlian.app.common.result.ResultCode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import online.longlian.common.enumeration.EmailVerifyBusinessType;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

/**
 * API 测试基类。
 * 每个测试方法前自动清空测试数据库，保证用例间完全隔离。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Slf4j
public abstract class BaseApiTest {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final AtomicLong ID_SEQ = new AtomicLong(100_000L);
    protected static final ObjectMapper TEST_OBJECT_MAPPER = new ObjectMapper();

    protected static JsonNode readJson(String json) {
        try {
            return TEST_OBJECT_MAPPER.readTree(json);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("测试 JSON 解析失败", exception);
        }
    }

    protected static String writeJson(Object value) {
        try {
            return TEST_OBJECT_MAPPER.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("测试 JSON 序列化失败", exception);
        }
    }

    protected static byte[] writeJsonBytes(Object value) {
        try {
            return TEST_OBJECT_MAPPER.writeValueAsBytes(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("测试 JSON 序列化失败", exception);
        }
    }

    protected LocalDateTime testNow() {
        return LocalDateTime.now(BUSINESS_ZONE);
    }

    protected long nextId() {
        return ID_SEQ.incrementAndGet();
    }

    @LocalServerPort
    protected int port;

    @Autowired
    private DatabaseCleanupUtil databaseCleanupUtil;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    protected PasswordEncoder passwordEncoder;

    @Autowired
    protected StringRedisTemplate stringRedisTemplate;

    private Long requestOrgId;

    protected void useRequestOrg(long orgId) {
        this.requestOrgId = orgId;
    }

    @BeforeAll
    void baseBeforeAll() {
        log.info("=== 开始测试数据库初始化 ===");
        int maxRetries = 3;
        for (int i = 0; i < maxRetries; i++) {
            try {
                databaseCleanupUtil.initSchema();
                log.info("=== 数据库初始化成功 ===");
                return;
            } catch (Exception e) {
                log.error("=== 数据库初始化失败（第{}次尝试） ===", i + 1, e);
                if (i < maxRetries - 1) {
                    try {
                        Thread.sleep(3000);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException("数据库初始化被中断", ie);
                    }
                } else {
                    throw new RuntimeException("数据库初始化失败，已重试" + maxRetries + "次", e);
                }
            }
        }
    }

    @BeforeEach
    void baseSetUp() {
        requestOrgId = null;
        try {
            RestAssured.port = port;
            RestAssured.baseURI = "http://localhost";
            databaseCleanupUtil.truncateAllTables();
            seedDefaultOrgPermissions();
            flushTestRedis();
        } catch (Exception e) {
            log.error("测试数据清理失败", e);
            throw new RuntimeException("测试数据清理失败: " + e.getMessage(), e);
        }
    }

    private void flushTestRedis() {
        stringRedisTemplate.execute((RedisCallback<Object>) connection -> {
            connection.serverCommands().flushDb();
            return null;
        });
    }

    /**
     * 登录并返回 JWT token
     */
    protected String loginAs(String username, String password) {
        Response response = given()
                .contentType(ContentType.JSON)
                .body(Map.of("username", username, "password", password))
                .post("/app/session/pwd");

        if (response.statusCode() != 200 || response.jsonPath().getInt("code") != 0) {
            throw new RuntimeException("用户端登录失败: " + response.jsonPath().getString("msg"));
        }

        return response.jsonPath().getString("data.token");
    }

    /**
     * 登录管理端并返回 JWT token
     */
    protected String adminLoginAs(String username, String password) {
        Response response = given()
                .contentType(ContentType.JSON)
                .body(Map.of("username", username, "password", password))
                .post("/admin/session");
        if (response.statusCode() != 200 || response.jsonPath().getInt("code") != 0) {
            throw new RuntimeException("管理端登录失败: " + response.jsonPath().getString("msg"));
        }

        return response.jsonPath().getString("data.token");
    }

    /**
     * 直接向数据库插入测试用户（供测试前置数据使用）
     */
    protected void createTestUser(long userId, String username, String password, String email) {
        jdbcTemplate.update(
                "INSERT INTO `user` (id, username, password, nickname, email) VALUES (?, ?, ?, ?, ?)",
                userId, username, passwordEncoder.encode(password), username, email
        );
    }

    /**
     * 直接向数据库插入测试管理员（供测试前置数据使用）
     */
    protected void createAdmin(long id, String username, String password, String role) {
        jdbcTemplate.update(
                "INSERT INTO `admin` (id, username, password, role) VALUES (?, ?, ?, ?)",
                id, username, passwordEncoder.encode(password), role
        );
    }

    /**
     * 创建组织
     */
    protected void createOrganization(long orgId, String name) {
        jdbcTemplate.update(
                "INSERT INTO `organization` (id, name, creator_id, status) VALUES (?, ?, 0, 1)",
                orgId, name
        );
    }

    /**
     * 预置第一版 14 个组织管理端权限定义（与 db/seed/base_data.sql 一致）
     */
    protected void seedDefaultOrgPermissions() {
        jdbcTemplate.execute("""
                INSERT IGNORE INTO `org_permission` (`id`, `code`, `name`, `group_name`, `description`, `sort_order`, `status`) VALUES
                  (1,  'org:projects',          '企划管理',       '内容与配置', '管理本组织企划列表与启停状态',                 10,  1),
                  (2,  'org:files',             '文件管理',       '内容与配置', '浏览、批量下载与弃置组织提交文件',             20,  1),
                  (3,  'org:project-types',     '企划类型管理',   '内容与配置', '维护组织企划类型与自定义表单',                 30,  1),
                  (4,  'org:preset-tags',       '预制标签管理',   '内容与配置', '维护组织预制标签',                             40,  1),
                  (5,  'org:preset-fields',     '表单字段管理',   '内容与配置', '维护组织预置表单字段',                         50,  1),
                  (6,  'org:members',           '成员管理',       '成员与审核', '查看成员列表、任务统计与启停普通成员',         60,  1),
                  (7,  'org:invites',           '邀请码管理',     '成员与审核', '查看、生成与吊销组织邀请码',                   70,  1),
                  (8,  'org:applications',      '入组申请审核',   '成员与审核', '查看并审核成员入组申请',                       80,  1),
                  (9,  'org:deletion-requests', '删除请求审核',   '成员与审核', '查看并审核企划与项目删除申请',                 90,  1),
                  (10, 'org:tasks',             '原子任务管理',   '流程与组织', '维护组织原子任务定义',                         100, 1),
                  (11, 'org:workflows',         '工作流模板管理', '流程与组织', '维护组织工作流模板',                           110, 1),
                  (12, 'org:webhooks',          'Webhook 管理',   '流程与组织', '维护组织 Webhook 订阅与投递重放',              120, 1),
                  (13, 'org:settings',          '组织设置',       '流程与组织', '修改组织名称、头像与简介',                     130, 1),
                  (14, 'org:planning-override', '企划代管',       '企划协作',   '用户端跨企划代管（打回、分配、代提交、标记完成等）', 140, 1)
                """);
    }

    /**
     * 创建组织成员关联；若传入存量角色 ORG_ADMIN，则自动绑定该组织默认全权限角色以兼容既有测试用例。
     */
    protected void createOrganizationMember(long id, long orgId, long userId, String orgRole) {
        jdbcTemplate.update(
                "INSERT INTO `organization_member` (id, org_id, user_id, org_role, status) VALUES (?, ?, ?, ?, 1)",
                id, orgId, userId, orgRole
        );
        if ("ORG_ADMIN".equals(orgRole)) {
            long defaultRoleId = ensureDefaultAdminRoleForTest(orgId);
            jdbcTemplate.update(
                    "INSERT IGNORE INTO `org_member_role` (id, org_id, member_id, role_id) VALUES (?, ?, ?, ?)",
                    nextId(), orgId, id, defaultRoleId
            );
        }
    }

    protected long ensureDefaultAdminRoleForTest(long orgId) {
        java.util.List<Long> existing = jdbcTemplate.queryForList(
                "SELECT id FROM `org_role` WHERE org_id = ? AND name = '组织管理员' AND deleted_at IS NULL LIMIT 1",
                Long.class, orgId);
        if (!existing.isEmpty()) {
            return existing.get(0);
        }
        long roleId = nextId();
        jdbcTemplate.update(
                "INSERT INTO `org_role` (id, org_id, name, description) VALUES (?, ?, '组织管理员', '默认组织管理员角色')",
                roleId, orgId);
        for (long permId = 1; permId <= 14; permId++) {
            jdbcTemplate.update(
                    "INSERT IGNORE INTO `org_role_permission` (id, org_id, role_id, permission_id) VALUES (?, ?, ?, ?)",
                    nextId(), orgId, roleId, permId);
        }
        return roleId;
    }

    protected void createResource(long resourceId, long orgId, long creatorId) {
        jdbcTemplate.update(
                "INSERT INTO `resource` (id, org_id, storage_type, storage_key, file_name, file_ext, file_size, file_mime, biz_type, biz_id, process_status, creator_id, created_at, updated_at) " +
                        "VALUES (?, ?, 1, ?, 'test.png', 'png', 1, 'image/png', 'avatar', 0, 1, ?, NOW(), NOW())",
                resourceId, orgId, "avatar/" + resourceId + ".png", creatorId
        );
    }

    /**
     * 一次性创建用户及其组织（包含：组织 + 用户（设置默认组织）+ 组织成员）
     */
    protected void createUserWithOrganization(long userId, String username, String password,
                                               String email,
                                               long orgMemberId, long orgId, String orgRole) {
        createOrganization(orgId, "组织" + orgId);
        createTestUser(userId, username, password, email);
        jdbcTemplate.update("UPDATE `user` SET default_org_id = ? WHERE id = ?", orgId, userId);
        createOrganizationMember(orgMemberId, orgId, userId, orgRole);
        useRequestOrg(orgId);
    }

    /**
     * 创建带默认 Content-Type 的请求规范
     */
    protected RequestSpecification request() {
        return given().contentType(ContentType.JSON);
    }

    /**
     * 只带登录令牌，不声明组织。用户级接口用这个。
     */
    protected RequestSpecification userRequest(String token) {
        return request().header("Authorization", "Bearer " + token);
    }

    /**
     * 带登录令牌；若当前用例通过 {@link #useRequestOrg(long)} 指定了组织，则附带 X-Org-Id。
     */
    protected RequestSpecification authRequest(String token) {
        RequestSpecification spec = userRequest(token);
        if (requestOrgId != null) {
            spec.header(OrganizationScopeInterceptor.ORG_ID_HEADER, Long.toString(requestOrgId));
        }
        return spec;
    }

    protected RequestSpecification authRequest(String token, long orgId) {
        return userRequest(token).header(OrganizationScopeInterceptor.ORG_ID_HEADER, Long.toString(orgId));
    }

    protected String createRootAdmin() {
        long id = nextId();
        createAdmin(id, "root_" + id, "123456", "root");
        return adminLoginAs("root_" + id, "123456");
    }

    protected String createNormalAdmin() {
        long id = nextId();
        createAdmin(id, "admin_" + id, "123456", "normal");
        return adminLoginAs("admin_" + id, "123456");
    }

    /**
     * 创建一次性密码（OTP）记录
     */
    protected void createOTP(String code, Integer bizType, Long creatorId, LocalDateTime expiredAt) {
        jdbcTemplate.update(
                "INSERT INTO `one_time_password` (id, code, expired_at, max_uses, use_count, biz_type, status, creator_id) VALUES (?, ?, ?, 1, 0, ?, 0, ?)",
                nextId(), code, expiredAt, bizType, creatorId
        );
    }

    /**
     * 生成递增的唯一短 ID（避免同毫秒冲突且不超出 DTO 长度限制）
     */
    protected long uniqueId() {
        return nextId();
    }

    /**
     * 创建邮箱验证码 OTP（默认 30 分钟后过期）
     */
    protected void createEmailVerifyOTP(String code, Long creatorId, String receiver) {
        createEmailVerifyOTP(code, creatorId, receiver, EmailVerifyBusinessType.REGISTER);
    }

    protected void createEmailVerifyOTP(String code, Long creatorId, String receiver,
                                        EmailVerifyBusinessType businessType) {
        long otpId = nextId();
        jdbcTemplate.update(
                "INSERT INTO `one_time_password` (id, code, expired_at, max_uses, use_count, biz_type, status, creator_id) VALUES (?, ?, ?, 1, 0, ?, 0, ?)",
                otpId, code, testNow().plusMinutes(30), 3, creatorId
        );
        jdbcTemplate.update(
                "INSERT INTO `email_verify_otp` (id, otp_id, receiver, business_type, send_status) VALUES (?, ?, ?, ?, ?)",
                otpId, otpId, receiver, businessType.getCode(), 1
        );
    }

    /**
     * 创建加入组织邀请码，默认 30 分钟后到期。
     */
    protected void createOrganizationUserInviteOTP(String code, Long orgId) {
        createOrganizationInviteCode(code, 2, orgId, testNow().plusMinutes(30), 0, null);
    }

    /**
     * 创建创建组织邀请码，默认 30 分钟后到期。
     */
    protected void createOrganizationCreateInviteOTP(String code) {
        createOrganizationInviteCode(code, 1, null, testNow().plusMinutes(30), 0, null);
    }

    protected long createOrganizationInviteCode(String code, int bizType, Long orgId, LocalDateTime expiredAt,
                                                int accepted, LocalDateTime acceptedAt) {
        long id = nextId();
        jdbcTemplate.update(
                "INSERT INTO `one_time_password` (id, code, expired_at, used_at, max_uses, use_count, biz_type, status, creator_id) VALUES (?, ?, ?, ?, 1, ?, ?, ?, 0)",
                id, code, expiredAt, acceptedAt, accepted == 0 ? 0 : 1, bizType, accepted
        );
        if (bizType == 1) {
            jdbcTemplate.update("INSERT INTO `organization_create_otp` (id, otp_id) VALUES (?, ?)", id, id);
        } else {
            jdbcTemplate.update(
                    "INSERT INTO `organization_join_otp` (id, otp_id, org_id) VALUES (?, ?, ?)",
                    id, id, orgId
            );
        }
        return id;
    }

    protected Map<String, String> inviteExpiryBody() {
        return Map.of("expiredAt", "2099-01-01 00:00:00");
    }

    protected ProjectFixture projectFixture() {
        return new ProjectFixture(jdbcTemplate);
    }

    protected WorkflowFixture workflowFixture() {
        return new WorkflowFixture(jdbcTemplate);
    }

    protected ValidatableResponse assertSuccess(Response response) {
        return response.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));
    }

    protected ValidatableResponse assertError(Response response, ResultCode expected) {
        return response.then()
                .statusCode(200)
                .body("code", equalTo(expected.getCode()));
    }

    protected void assertErrorCode(Response response, int expectedCode) {
        response.then().body("code", equalTo(expectedCode));
    }
}
