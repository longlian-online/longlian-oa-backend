package online.longlian.app.infra.captcha;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.properties.CaptchaProperties;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.pojo.bo.common.CaptchaConfigResultBO;
import online.longlian.app.pojo.bo.common.CaptchaVerifyParamsBO;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/**
 * 通用 FCaptcha 验票入口：决定公开配置，并把票据交给人机验证服务复核。
 * 决不把验票地址或密钥暴露给浏览器；网络、状态、解析失败一律拒绝受保护操作。
 */
@Slf4j
@Service
public class CaptchaService {
    private static final Set<String> UNAVAILABLE_ERROR_CODES = Set.of(
            "invalid-input-secret", "missing-input-secret", "internal-error");

    private final CaptchaProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient client;

    public CaptchaService(CaptchaProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.client = properties.isEnabled() ? HttpClient.newBuilder()
                .connectTimeout(properties.getConnectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build() : null;
    }

    public CaptchaConfigResultBO getConfig() {
        if (!properties.isEnabled()) {
            return CaptchaConfigResultBO.builder().enabled(false).build();
        }
        return CaptchaConfigResultBO.builder()
                .enabled(true)
                .serverUrl(properties.getServerUrl().toString())
                .scriptUrl(properties.getScriptUrl().toString())
                .siteKey(properties.getSiteKey())
                .build();
    }

    public void verify(CaptchaVerifyParamsBO params) {
        if (!properties.isEnabled()) return;
        JsonNode verdict = requestVerdict(params);
        if (verdict == null || !verdict.isObject()) {
            throw new AppException(ResultCode.CAPTCHA_UNAVAILABLE);
        }
        JsonNode success = verdict.get("success");
        if (success == null || !success.isBoolean()) {
            throw new AppException(ResultCode.CAPTCHA_UNAVAILABLE);
        }
        if (!success.booleanValue()) {
            throw rejectedVerdictException(verdict);
        }
        verifyVerdictContext(verdict, params);
    }

    private AppException rejectedVerdictException(JsonNode verdict) {
        JsonNode errors = verdict.get("error-codes");
        if (errors != null && errors.isArray()) {
            for (JsonNode code : errors) {
                if (code.isTextual() && UNAVAILABLE_ERROR_CODES.contains(code.asText())) {
                    return new AppException(ResultCode.CAPTCHA_UNAVAILABLE);
                }
            }
        }
        return new AppException(ResultCode.CAPTCHA_INVALID);
    }

    private void verifyVerdictContext(JsonNode verdict, CaptchaVerifyParamsBO params) {
        String hostname = textField(verdict, "hostname");
        String action = textField(verdict, "action");
        if (hostname == null
                || !properties.getAllowedHostnames().contains(hostname.toLowerCase(Locale.ROOT))
                || !params.getAction().getValue().equals(action)) {
            throw new AppException(ResultCode.CAPTCHA_INVALID);
        }
    }

    private static String textField(JsonNode object, String field) {
        JsonNode node = object.get(field);
        return node != null && node.isTextual() ? node.asText() : null;
    }

    private JsonNode requestVerdict(CaptchaVerifyParamsBO params) {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("secret", properties.getVerifySecret());
        body.put("response", params.getToken());
        if (properties.isBindIp() && params.getRemoteIp() != null) {
            body.put("remoteip", params.getRemoteIp());
        }
        try {
            HttpRequest request = HttpRequest.newBuilder(properties.getVerifyUrl())
                    .timeout(properties.getReadTimeout())
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body), StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) throw new AppException(ResultCode.CAPTCHA_UNAVAILABLE);
            return objectMapper.readTree(response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AppException(ResultCode.CAPTCHA_UNAVAILABLE);
        } catch (IOException | JacksonException e) {
            log.warn("人机验证服务请求失败 | type={}", e.getClass().getSimpleName());
            throw new AppException(ResultCode.CAPTCHA_UNAVAILABLE);
        }
    }

    @PreDestroy
    public void close() {
        if (client != null) client.close();
    }
}
