package online.longlian.app.common.constants;

import org.springframework.http.HttpMethod;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import java.util.ArrayList;
import java.util.List;

public class SecurityConstants {
    private static final List<RequestMatcher> PERMIT_ALL_MATCHERS = List.of(
            new AntPathRequestMatcher("/common/system/info", HttpMethod.GET.name()),
            new AntPathRequestMatcher("/common/captcha/config", HttpMethod.GET.name()),
            new AntPathRequestMatcher("/admin/captcha/config", HttpMethod.GET.name()),
            new AntPathRequestMatcher("/app/session/pwd", HttpMethod.POST.name()),
            new AntPathRequestMatcher("/app/session/email", HttpMethod.POST.name()),
            new AntPathRequestMatcher("/app/session/mfa/verify", HttpMethod.POST.name()),
            new AntPathRequestMatcher("/admin/session", HttpMethod.POST.name()),
            new AntPathRequestMatcher("/admin/session/mfa/verify", HttpMethod.POST.name()),
            new AntPathRequestMatcher("/app/session/email/code", HttpMethod.POST.name()),
            new AntPathRequestMatcher("/app/session/refresh", HttpMethod.POST.name()),
            new AntPathRequestMatcher("/app/user/password", HttpMethod.PUT.name()),
            new AntPathRequestMatcher("/app/user/register/create-organization", HttpMethod.POST.name()),
            new AntPathRequestMatcher("/app/user/register/join-organization", HttpMethod.POST.name()),
            new AntPathRequestMatcher("/app/user/register/join-organization/invite-info", HttpMethod.GET.name()),
            // 使用带有效期的 HMAC 签名授权读取，确保浏览器图片请求也能安全访问。
            new AntPathRequestMatcher("/common/file/local", HttpMethod.GET.name()),
            new AntPathRequestMatcher("/common/file/local", HttpMethod.PUT.name()),
            new AntPathRequestMatcher("/error")
    );

    /**
     * Swagger/OpenAPI 文档路径。仅当 springdoc 开启时应并入免鉴权白名单
     *（与 application-dev.yml / application-local.yml 惯例一致）。
     */
    private static final List<RequestMatcher> SWAGGER_PERMIT_ALL_MATCHERS = List.of(
            new AntPathRequestMatcher("/swagger-ui.html"),
            new AntPathRequestMatcher("/swagger-ui/**"),
            new AntPathRequestMatcher("/v3/api-docs/**"),
            new AntPathRequestMatcher("/swagger-resources/**")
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
