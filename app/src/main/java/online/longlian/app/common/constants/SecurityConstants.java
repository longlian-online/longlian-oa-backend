package online.longlian.app.common.constants;

import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import java.util.ArrayList;
import java.util.List;

public class SecurityConstants {
    private static final List<RequestMatcher> PERMIT_ALL_MATCHERS = List.of(
            PathPatternRequestMatcher.pathPattern(HttpMethod.GET, "/common/system/info"),
            PathPatternRequestMatcher.pathPattern(HttpMethod.GET, "/common/captcha/config"),
            PathPatternRequestMatcher.pathPattern(HttpMethod.GET, "/admin/captcha/config"),
            PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/app/session/pwd"),
            PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/app/session/email"),
            PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/admin/session"),
            PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/app/session/email/code"),
            PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/app/session/refresh"),
            PathPatternRequestMatcher.pathPattern(HttpMethod.PUT, "/app/user/password"),
            PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/app/user/register/create-organization"),
            PathPatternRequestMatcher.pathPattern(HttpMethod.POST, "/app/user/register/join-organization"),
            PathPatternRequestMatcher.pathPattern(HttpMethod.GET, "/app/user/register/join-organization/invite-info"),
            // 使用带有效期的 HMAC 签名授权读取，确保浏览器图片请求也能安全访问。
            PathPatternRequestMatcher.pathPattern(HttpMethod.GET, "/common/file/local"),
            PathPatternRequestMatcher.pathPattern(HttpMethod.PUT, "/common/file/local"),
            PathPatternRequestMatcher.pathPattern("/error")
    );

    /**
     * Swagger/OpenAPI 文档路径。仅当 springdoc 开启时应并入免鉴权白名单
     *（与 application-dev.yml / application-local.yml 惯例一致）。
     */
    private static final List<RequestMatcher> SWAGGER_PERMIT_ALL_MATCHERS = List.of(
            PathPatternRequestMatcher.pathPattern("/swagger-ui.html"),
            PathPatternRequestMatcher.pathPattern("/swagger-ui/**"),
            PathPatternRequestMatcher.pathPattern("/v3/api-docs/**"),
            PathPatternRequestMatcher.pathPattern("/swagger-resources/**")
    );

    /**
     * 免鉴权路径白名单（不含 Swagger）。返回不可变列表，防止调用方篡改鉴权规则。
     */
    public static List<RequestMatcher> getPermitAllMatchers() {
        return PERMIT_ALL_MATCHERS;
    }

    /**
     * Swagger/OpenAPI 免鉴权路径。请仅在 springdoc.api-docs.enabled=true 时使用。
     */
    public static List<RequestMatcher> getSwaggerPermitAllMatchers() {
        return SWAGGER_PERMIT_ALL_MATCHERS;
    }

    /**
     * 免鉴权路径白名单。
     *
     * @param includeSwagger 是否并入 Swagger 路径；应对齐 {@code springdoc.api-docs.enabled}
     */
    public static List<RequestMatcher> getPermitAllMatchers(boolean includeSwagger) {
        if (!includeSwagger) {
            return PERMIT_ALL_MATCHERS;
        }
        List<RequestMatcher> combined = new ArrayList<>(PERMIT_ALL_MATCHERS.size() + SWAGGER_PERMIT_ALL_MATCHERS.size());
        combined.addAll(PERMIT_ALL_MATCHERS);
        combined.addAll(SWAGGER_PERMIT_ALL_MATCHERS);
        return List.copyOf(combined);
    }

    private SecurityConstants() {
    }
}
