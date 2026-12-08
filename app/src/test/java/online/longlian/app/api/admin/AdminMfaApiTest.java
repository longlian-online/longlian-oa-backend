package online.longlian.app.api.admin;

import io.restassured.response.Response;
import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.infra.mfa.TotpVerifier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.*;

public class AdminMfaApiTest extends BaseApiTest {

    @Autowired
    private TotpVerifier totpVerifier;

    @Test
    void shouldCompleteAdminSelfMfaAndTwoStepLogin() {
        createAdmin(3001L, "rootmfa", "Admin123", "root");
        String token = adminLoginAs("rootmfa", "Admin123");

        // 1. 初始化并开启 TOTP
        Response initResp = authRequest(token)
                .body(Map.of("password", "Admin123"))
                .post("/admin/profile/mfa/totp/init");
        initResp.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));
        String setupToken = initResp.jsonPath().getString("data.setupToken");
        String secret = initResp.jsonPath().getString("data.manualSecret");

        long nowSec = Instant.now().getEpochSecond();
        String setupCode = totpVerifier.generateCode(secret, nowSec - 30);
        Response confirmResp = authRequest(token)
                .body(Map.of("setupToken", setupToken, "code", setupCode))
                .post("/admin/profile/mfa/totp/confirm");
        confirmResp.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.recoveryCodes", hasSize(8));
        List<String> recoveryCodes = confirmResp.jsonPath().getList("data.recoveryCodes");

        // 2. 管理端登录进入 2FA 挑战
        Response loginResp = request()
                .body(Map.of("username", "rootmfa", "password", "Admin123"))
                .post("/admin/session");
        loginResp.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.mfaRequired", equalTo(true))
                .body("data.mfaChallengeToken", notNullValue())
                .body("data.token", nullValue());
        String challengeToken = loginResp.jsonPath().getString("data.mfaChallengeToken");

        // 3. 管理员 challengeToken 不能用于用户端接口
        request()
                .body(Map.of("challengeToken", challengeToken, "method", "TOTP", "code", totpVerifier.generateCode(secret, nowSec)))
                .post("/app/session/mfa/verify")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));

        // 4. 在管理端校验通过
        request()
                .body(Map.of("challengeToken", challengeToken, "method", "TOTP", "code", totpVerifier.generateCode(secret, nowSec)))
                .post("/admin/session/mfa/verify")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.mfaRequired", equalTo(false))
                .body("data.token", notNullValue());

        // 4.5 查询管理员 2FA 状态、列表 mfaEnabled 字段与重新生成恢复码
        authRequest(token)
                .get("/admin/profile/mfa/status")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.enabled", equalTo(true));
        authRequest(token)
                .get("/admin/admins/")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.list[0].mfaEnabled", equalTo(true));
        Response regenResp = authRequest(token)
                .body(Map.of("code", totpVerifier.generateCode(secret, nowSec + 30)))
                .post("/admin/profile/mfa/recovery-codes/regenerate");
        regenResp.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.recoveryCodes", hasSize(8));
        recoveryCodes = regenResp.jsonPath().getList("data.recoveryCodes");

        // 5. 关闭 2FA 并签发新 token
        Response disableResp = authRequest(token)
                .body(Map.of("password", "Admin123", "method", "RECOVERY_CODE", "code", recoveryCodes.get(0)))
                .post("/admin/profile/mfa/disable");
        disableResp.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.token", notNullValue());
    }

    @Test
    void shouldResetUserAndOtherAdminMfaFromAdminPortal() {
        createAdmin(3010L, "rootops", "Admin123", "root");
        createAdmin(3011L, "normalops", "Admin123", "normal");
        createTestUser(3020L, "targetuser", "Pass1234", "target@example.com");

        String rootToken = adminLoginAs("rootops", "Admin123");
        String normalAdminToken = adminLoginAs("normalops", "Admin123");
        String userToken = loginAs("targetuser", "Pass1234");

        // 给普通用户开启 2FA
        Response userInit = authRequest(userToken)
                .body(Map.of("verifyType", "PASSWORD", "password", "Pass1234"))
                .post("/app/user/mfa/totp/init");
        String userSecret = userInit.jsonPath().getString("data.manualSecret");
        authRequest(userToken)
                .body(Map.of(
                        "setupToken", userInit.jsonPath().getString("data.setupToken"),
                        "code", totpVerifier.generateCode(userSecret, Instant.now().getEpochSecond())
                ))
                .post("/app/user/mfa/totp/confirm")
                .then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        // 给普通管理员开启 2FA
        Response adminInit = authRequest(normalAdminToken)
                .body(Map.of("password", "Admin123"))
                .post("/admin/profile/mfa/totp/init");
        String adminSecret = adminInit.jsonPath().getString("data.manualSecret");
        authRequest(normalAdminToken)
                .body(Map.of(
                        "setupToken", adminInit.jsonPath().getString("data.setupToken"),
                        "code", totpVerifier.generateCode(adminSecret, Instant.now().getEpochSecond())
                ))
                .post("/admin/profile/mfa/totp/confirm")
                .then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        // 管理端查询用户安全列表可见 mfaEnabled=true
        authRequest(rootToken)
                .queryParam("keyword", "targetuser")
                .get("/admin/users/")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(1))
                .body("data.list[0].mfaEnabled", equalTo(true));

        // 重置普通用户 2FA 后，目标用户原 token 失效
        authRequest(rootToken)
                .body(Map.of("reason", "用户丢失验证器设备"))
                .post("/admin/users/3020/mfa/reset")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        authRequest(userToken)
                .get("/app/user/mfa/status")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));

        // root 重置其他管理员 2FA 成功，且目标管理员原 token 失效；不能重置自己
        authRequest(rootToken)
                .body(Map.of("reason", "测试自重置"))
                .post("/admin/admins/3010/mfa/reset")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));

        authRequest(rootToken)
                .body(Map.of("reason", "管理员更换设备"))
                .post("/admin/admins/3011/mfa/reset")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        authRequest(normalAdminToken)
                .get("/admin/profile/mfa/status")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));
    }
}
