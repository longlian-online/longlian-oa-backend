package online.longlian.app.api.app;

import io.restassured.response.Response;
import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.result.ResultCode;
import online.longlian.common.enumeration.EmailVerifyBusinessType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

public class SessionApiTest extends BaseApiTest {

    // ========== 密码登录 ==========

    /**
     * 用户端密码登录成功
     */
    @Test
    void shouldLoginSuccessfully() {
        createUserWithOrganization(1L, "testuser", "123456", "test@example.com", 1L, 1L, "ORG_ADMIN");

        Response response = request()
                .body(Map.of("username", "testuser", "password", "123456"))
                .post("/app/session/pwd");

        response
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.token", notNullValue())
                .body("data.userId", notNullValue());
    }

    /**
     * 密码错误登录失败
     */
    @Test
    void shouldFailWithWrongPassword() {
        createTestUser(1L, "testuser", "123456", "test@example.com");

        Response response = request()
                .body(Map.of("username", "testuser", "password", "wrongpassword"))
                .post("/app/session/pwd");

        response
                .then()
                .statusCode(200)
                .body("code", not(equalTo(0)));
    }

    /**
     * 用户名不存在登录失败
     */
    @Test
    void shouldFailWithNonexistentUser() {
        Response response = request()
                .body(Map.of("username", "nonexistent", "password", "123456"))
                .post("/app/session/pwd");

        response
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.USER_NOT_EXIT.getCode()));
    }

    /**
     * 禁用用户存在待审批入组申请时，登录应明确提示审批状态。
     */
    @Test
    void shouldReportPendingGroupApplicationWhenDisabledUserLogsIn() {
        createTestUser(1L, "pendinguser", "123456", "pending@example.com");
        jdbcTemplate.update("UPDATE `user` SET status = 0 WHERE id = 1");
        jdbcTemplate.update(
                "INSERT INTO `group_application` (id, org_id, user_id, status, application_type, username, nickname, email, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW(), NOW())",
                1L, 1L, 1L, 0, 0, "pendinguser", "待审批用户", "pending@example.com");

        Response response = request()
                .body(Map.of("username", "pendinguser", "password", "123456"))
                .post("/app/session/pwd");

        response
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.OPERATION_FAIL.getCode()))
                .body("msg", equalTo("操作失败，入组申请审批中，请耐心等待"));
    }

    // ========== 验证码登录 ==========

    /**
     * 通过邮箱验证码登录成功
     */
    @Test
    void shouldLoginByCodeSuccessfully() {
        createUserWithOrganization(1L, "testuser", "123456", "test@example.com", 1L, 1L, "ORG_ADMIN");

        createEmailVerifyOTP("123456", 1L, "test@example.com", EmailVerifyBusinessType.LOGIN);

        Response response = request()
                .body(Map.of("email", "test@example.com", "code", "123456"))
                .post("/app/session/email");

        response
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.token", notNullValue());
    }

    /**
     * 验证码错误时登录失败
     */
    @Test
    void shouldFailLoginByCodeWithWrongCode() {
        createTestUser(1L, "testuser", "123456", "test@example.com");

        Response response = request()
                .body(Map.of("email", "test@example.com", "code", "000000"))
                .post("/app/session/email");

        response
                .then()
                .statusCode(200)
                .body("code", not(equalTo(0)));
    }

    /**
     * 邮箱不存在时验证码登录失败
     */
    @Test
    void shouldFailLoginByCodeWithNonexistentEmail() {
        Response response = request()
                .body(Map.of("email", "nonexistent@example.com", "code", "123456"))
                .post("/app/session/email");

        response
                .then()
                .statusCode(200)
                .body("code", not(equalTo(0)));
    }

    /**
     * 邮箱格式不正确时验证码登录失败
     */
    @Test
    void shouldFailLoginByCodeWithInvalidEmail() {
        Response response = request()
                .body(Map.of("email", "invalid-email", "code", "123456"))
                .post("/app/session/email");

        response
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    /**
     * 邮箱为空时验证码登录失败
     */
    @Test
    void shouldFailLoginByCodeWithEmptyEmail() {
        Response response = request()
                .body(Map.of("email", "", "code", "123456"))
                .post("/app/session/email");

        response
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    /**
     * 验证码为空时登录失败
     */
    @Test
    void shouldFailLoginByCodeWithEmptyCode() {
        Response response = request()
                .body(Map.of("email", "test@example.com", "code", ""))
                .post("/app/session/email");

        response
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    /**
     * 验证码长度不为6位时登录失败
     */
    @Test
    void shouldFailLoginByCodeWithShortCode() {
        Response response = request()
                .body(Map.of("email", "test@example.com", "code", "12345"))
                .post("/app/session/email");

        response
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    // ========== 发送邮箱验证码 ==========

    /**
     * 发送邮箱验证码成功
     */
    @Test
    void shouldSendEmailCodeSuccessfully() {
        createTestUser(1L, "testuser", "123456", "test@example.com");
        Response response = request()
                .body(Map.of("email", "test@example.com", "businessType", "LOGIN"))
                .post("/app/session/email/code");

        response
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));
    }

    @ParameterizedTest
    @EnumSource(value = EmailVerifyBusinessType.class, names = {"LOGIN", "FORGOT_PASSWORD"})
    void shouldRejectCodeForUnregisteredEmail(EmailVerifyBusinessType businessType) {
        request().body(Map.of("email", "new@example.com", "businessType", businessType.name()))
                .post("/app/session/email/code")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.USER_NOT_EXIT.getCode()))
                .body("msg", containsString("该邮箱尚未注册，请先注册"))
                .body("data", nullValue());

        assertEquals(0L, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM `one_time_password`", Long.class));
        assertEquals(0L, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM `email_verify_otp`", Long.class));
    }

    /**
     * 已占用邮箱发送注册验证码时应提示邮箱已存在，且不创建验证码记录。
     */
    @Test
    void shouldRejectRegisterCodeForExistingEmail() {
        createTestUser(1L, "existinguser", "123456", "registered@example.com");

        Response response = request()
                .body(Map.of("email", "registered@example.com", "businessType", "REGISTER"))
                .post("/app/session/email/code");

        response.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.OPERATION_FAIL.getCode()))
                .body("msg", containsString("邮箱已存在"));
        assertEquals(0L, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM `email_verify_otp` WHERE receiver = ?", Long.class, "registered@example.com"));
    }

    /**
     * 待审批用户已经占用邮箱，不能重复申请注册验证码。
     */
    @Test
    void shouldRejectRegisterCodeForPendingUserEmail() {
        createTestUser(1L, "pendinguser", "123456", "pending@example.com");
        jdbcTemplate.update("UPDATE `user` SET status = 0 WHERE id = 1");
        jdbcTemplate.update(
                "INSERT INTO `group_application` (id, org_id, user_id, status, application_type, username, nickname, email, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW(), NOW())",
                1L, 1L, 1L, 0, 0, "pendinguser", "待审批用户", "pending@example.com");

        request().body(Map.of("email", "pending@example.com", "businessType", "REGISTER"))
                .post("/app/session/email/code")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.OPERATION_FAIL.getCode()))
                .body("msg", containsString("邮箱已存在"));
    }

    /**
     * 未占用邮箱可以正常申请注册验证码。
     */
    @Test
    void shouldSendRegisterCodeForUnusedEmail() {
        request().body(Map.of("email", "new@example.com", "businessType", "REGISTER"))
                .post("/app/session/email/code")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));
    }

    /**
     * 已注册邮箱找回密码时仍可申请验证码。
     */
    @Test
    void shouldSendForgotPasswordCodeForExistingEmail() {
        createTestUser(1L, "existinguser", "123456", "registered@example.com");

        request().body(Map.of("email", "registered@example.com", "businessType", "FORGOT_PASSWORD"))
                .post("/app/session/email/code")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));
    }

    /**
     * 已注册邮箱仍可申请登录验证码。
     */
    @Test
    void shouldSendLoginCodeForExistingEmail() {
        createTestUser(1L, "existinguser", "123456", "registered@example.com");

        request().body(Map.of("email", "registered@example.com", "businessType", "LOGIN"))
                .post("/app/session/email/code")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));
    }

    /**
     * 重发验证码后，旧验证码立即失效，不再可用于登录。
     */
    @Test
    void shouldInvalidatePreviousCodeAfterResending() {
        createTestUser(1L, "testuser", "123456", "test@example.com");
        createEmailVerifyOTP("OLD123", 1L, "test@example.com", EmailVerifyBusinessType.LOGIN);
        // 回退创建时间绕过 60 秒发送频控，让重发请求走到废弃旧验证码的逻辑
        jdbcTemplate.update(
                "UPDATE `email_verify_otp` SET created_at = DATE_SUB(NOW(), INTERVAL 2 MINUTE) WHERE receiver = ?",
                "test@example.com");

        request().body(Map.of("email", "test@example.com", "businessType", "LOGIN"))
                .post("/app/session/email/code")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        request().body(Map.of("email", "test@example.com", "code", "OLD123"))
                .post("/app/session/email")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.OPERATION_FAIL.getCode()))
                .body("msg", containsString("已过期"));
    }

    /**
     * 邮箱为空时发送验证码失败
     */
    @Test
    void shouldFailSendCodeWithEmptyEmail() {
        Response response = request()
                .body(Map.of("email", "", "businessType", "LOGIN"))
                .post("/app/session/email/code");

        response
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    /**
     * 邮箱格式不正确时发送验证码失败
     */
    @Test
    void shouldFailSendCodeWithInvalidEmail() {
        Response response = request()
                .body(Map.of("email", "not-an-email", "businessType", "LOGIN"))
                .post("/app/session/email/code");

        response
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    /**
     * 缺少业务类型时发送验证码失败
     */
    @Test
    void shouldFailSendCodeWithNullBusinessType() {
        Response response = request()
                .body(Map.of("email", "test@example.com"))
                .post("/app/session/email/code");

        response
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    // ========== 退出登录 ==========

    /**
     * 登出成功
     */
    @Test
    void shouldLogoutSuccessfully() {
        createUserWithOrganization(1L, "testuser", "123456", "test@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("testuser", "123456");

        Response response = authRequest(token)
                .delete("/app/session/");

        response
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));
    }

    /**
     * 使用黑名单 Token 访问接口失败（已登出）
     */
    @Test
    void shouldFailWithBlacklistedToken() {
        long uid = uniqueId();
        long oid = uniqueId();
        createUserWithOrganization(uid, "blacklistuser", "123456", "blacklist@example.com", uid, oid, "ORG_ADMIN");
        String token = loginAs("blacklistuser", "123456");

        authRequest(token).delete("/app/session/");

        Response response = userRequest(token).get("/app/user/");
        response.then().statusCode(200).body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));
    }

    /**
     * 使用无效 Token 访问受保护资源失败
     */
    @Test
    void shouldFailWithInvalidToken() {
        Response response = userRequest("invalid.token.here")
                .get("/app/user/");

        response
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));
    }

    /**
     * 无 Token 退出登录被 Spring Security 拦截
     */
    @Test
    void shouldLogoutWithoutAuthHeader() {
        Response response = request()
                .delete("/app/session/");

        response
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));
    }
}
