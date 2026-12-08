package online.longlian.app.api.app;

import io.restassured.response.Response;
import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.infra.mfa.TotpVerifier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;

public class UserMfaApiTest extends BaseApiTest {

    @Autowired
    private TotpVerifier totpVerifier;

    @Test
    void shouldCompleteUserMfaLifecycleAndTwoStepLogin() {
        createTestUser(2001L, "mfauser", "Pass1234", "mfauser@example.com");
        String firstToken = loginAs("mfauser", "Pass1234");
        String otherDeviceToken = loginAs("mfauser", "Pass1234");

        // 1. 初始状态未开启
        authRequest(firstToken)
                .get("/app/user/mfa/status")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.enabled", equalTo(false))
                .body("data.remainingRecoveryCodes", equalTo(0));

        // 2. 初始化 TOTP 绑定
        Response initResp = authRequest(firstToken)
                .body(Map.of("verifyType", "PASSWORD", "password", "Pass1234"))
                .post("/app/user/mfa/totp/init");
        initResp.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.setupToken", notNullValue())
                .body("data.otpauthUri", startsWith("otpauth://totp/"))
                .body("data.manualSecret", notNullValue());
        String setupToken = initResp.jsonPath().getString("data.setupToken");
        String secret = initResp.jsonPath().getString("data.manualSecret");

        // 3. 确认开启 TOTP（使用当前时间步长 -1 窗口，留出当前窗口给登录测试）
        long nowSec = Instant.now().getEpochSecond();
        String setupCode = totpVerifier.generateCode(secret, nowSec - 30);
        Response confirmResp = authRequest(firstToken)
                .body(Map.of("setupToken", setupToken, "code", setupCode))
                .post("/app/user/mfa/totp/confirm");
        confirmResp.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.recoveryCodes", hasSize(8));
        List<String> recoveryCodes = confirmResp.jsonPath().getList("data.recoveryCodes");

        // 4. 密码登录触发 2FA 挑战（不直接签发 token）
        Response pwdLoginResp = request()
                .body(Map.of("username", "mfauser", "password", "Pass1234"))
                .post("/app/session/pwd");
        pwdLoginResp.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.mfaRequired", equalTo(true))
                .body("data.mfaChallengeToken", notNullValue())
                .body("data.token", nullValue())
                .body("data.mfaMethods", hasItems("TOTP", "RECOVERY_CODE"));
        String challengeToken = pwdLoginResp.jsonPath().getString("data.mfaChallengeToken");

        // 5. 使用同一 TOTP 动态码重放应被拒绝（setupCode 已在步骤 3 占用）
        request()
                .body(Map.of("challengeToken", challengeToken, "method", "TOTP", "code", setupCode))
                .post("/app/session/mfa/verify")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.OPERATION_FAIL.getCode()));

        // 6. 使用当前时间步长的 TOTP 码校验通过
        String loginTotpCode = totpVerifier.generateCode(secret, nowSec);
        request()
                .body(Map.of("challengeToken", challengeToken, "method", "TOTP", "code", loginTotpCode))
                .post("/app/session/mfa/verify")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.mfaRequired", equalTo(false))
                .body("data.token", notNullValue())
                .body("data.refreshToken", notNullValue());

        // 7. 重新生成恢复码，随后使用新恢复码登录成功，且同一恢复码二次使用被拒绝
        Response regenResp = authRequest(firstToken)
                .body(Map.of("code", totpVerifier.generateCode(secret, nowSec + 30)))
                .post("/app/user/mfa/recovery-codes/regenerate");
        regenResp.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.recoveryCodes", hasSize(8));
        recoveryCodes = regenResp.jsonPath().getList("data.recoveryCodes");

        Response pwdLogin2 = request()
                .body(Map.of("username", "mfauser", "password", "Pass1234"))
                .post("/app/session/pwd");
        String challenge2 = pwdLogin2.jsonPath().getString("data.mfaChallengeToken");
        request()
                .body(Map.of("challengeToken", challenge2, "method", "RECOVERY_CODE", "code", recoveryCodes.get(0)))
                .post("/app/session/mfa/verify")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.remainingRecoveryCodes", equalTo(7));

        Response pwdLogin3 = request()
                .body(Map.of("username", "mfauser", "password", "Pass1234"))
                .post("/app/session/pwd");
        String challenge3 = pwdLogin3.jsonPath().getString("data.mfaChallengeToken");
        request()
                .body(Map.of("challengeToken", challenge3, "method", "RECOVERY_CODE", "code", recoveryCodes.get(0)))
                .post("/app/session/mfa/verify")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.OPERATION_FAIL.getCode()));

        // 8. 关闭 2FA（使用恢复码 + 当前密码）：返回新 token，同时其他设备旧 token 失效
        Response disableResp = authRequest(firstToken)
                .body(Map.of("password", "Pass1234", "method", "RECOVERY_CODE", "code", recoveryCodes.get(1)))
                .post("/app/user/mfa/disable");
        disableResp.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.token", notNullValue())
                .body("data.refreshToken", notNullValue());
        String freshToken = disableResp.jsonPath().getString("data.token");
        assertThat(freshToken).isNotBlank();

        // 其他设备旧 token 已失效
        authRequest(otherDeviceToken)
                .get("/app/user/mfa/status")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));

        // 新 token 可用且状态已关闭
        authRequest(freshToken)
                .get("/app/user/mfa/status")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.enabled", equalTo(false));
    }
}
