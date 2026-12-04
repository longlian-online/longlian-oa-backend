package online.longlian.app.api.admin;

import io.restassured.response.Response;
import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.result.ResultCode;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.hamcrest.Matchers.*;

public class AdminSessionApiTest extends BaseApiTest {

    /**
     * 管理端登录成功
     */
    @Test
    void shouldLoginSuccessfully() {
        createAdmin(1L, "admin", "123456", "root");

        Response response = request()
                .body(Map.of("username", "admin", "password", "123456"))
                .post("/admin/session");

        response
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("msg", notNullValue())
                .body("data.token", notNullValue())
                .body("data.adminId", notNullValue());
    }

    /**
     * 管理端密码错误登录失败
     */
    @Test
    void shouldFailWithWrongPassword() {
        createAdmin(2L, "admin2", "123456", "root");

        Response response = request()
                .body(Map.of("username", "admin2", "password", "wrongpassword"))
                .post("/admin/session");

        response
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    /**
     * 管理端用户名不存在登录失败
     */
    @Test
    void shouldFailWithNonexistentAdmin() {
        Response response = request()
                .body(Map.of("username", "nonexistent", "password", "123456"))
                .post("/admin/session");

        response
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.USER_NOT_EXIT.getCode()));
    }

    /**
     * 管理端登出成功
     */
    @Test
    void shouldLogoutSuccessfully() {
        createAdmin(3L, "admin3", "123456", "root");
        String token = adminLoginAs("admin3", "123456");

        Response response = authRequest(token)
                .delete("/admin/session");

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
        createAdmin(4L, "admin4", "123456", "root");
        String token = adminLoginAs("admin4", "123456");

        authRequest(token).delete("/admin/session");

        Response response = authRequest(token).get("/admin/admins/");
        response.then().statusCode(200).body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));
    }

    /**
     * 使用无效 Token 访问接口失败
     */
    @Test
    void shouldFailWithInvalidToken() {
        Response response = authRequest("invalid.token.here")
                .get("/admin/admins/");
        response.then().statusCode(200).body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));
    }

    /**
     * 用户名为空时登录失败
     */
    @Test
    void shouldFailWithEmptyUsername() {
        Response response = request()
                .body(Map.of("username", "", "password", "123456"))
                .post("/admin/session");
        response.then().statusCode(200).body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    /**
     * 密码为空时登录失败
     */
    @Test
    void shouldFailWithEmptyPassword() {
        Response response = request()
                .body(Map.of("username", "admin", "password", ""))
                .post("/admin/session");
        response.then().statusCode(200).body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    /**
     * 缺少用户名时登录失败
     */
    @Test
    void shouldFailWithMissingUsername() {
        Response response = request()
                .body(Map.of("password", "123456"))
                .post("/admin/session");
        response.then().statusCode(200).body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    /**
     * 缺少密码时登录失败
     */
    @Test
    void shouldFailWithMissingPassword() {
        Response response = request()
                .body(Map.of("username", "admin"))
                .post("/admin/session");
        response.then().statusCode(200).body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    /**
     * 用户名过长时登录失败
     */
    @Test
    void shouldFailWithTooLongUsername() {
        Response response = request()
                .body(Map.of("username", "a".repeat(33), "password", "123456"))
                .post("/admin/session");
        response.then().statusCode(200).body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    /**
     * 密码过短时登录失败
     */
    @Test
    void shouldFailWithTooShortPassword() {
        Response response = request()
                .body(Map.of("username", "admin", "password", "12345"))
                .post("/admin/session");
        response.then().statusCode(200).body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    /**
     * 登出时不带认证头失败
     */
    @Test
    void shouldLogoutSucceedWithoutAuthHeader() {
        Response response = request().delete("/admin/session");
        response.then().statusCode(200).body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));
    }

    /**
     * 使用无效 Token 登出失败
     */
    @Test
    void shouldLogoutFailedWithInvalidToken() {
        Response response = authRequest("invalid.token").delete("/admin/session");
        response.then().statusCode(200).body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));
    }
}
