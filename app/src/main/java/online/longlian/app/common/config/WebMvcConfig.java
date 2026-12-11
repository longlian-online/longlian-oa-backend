package online.longlian.app.common.config;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.interceptor.AdminRoleInterceptor;
import online.longlian.app.common.interceptor.CaptchaInterceptor;
import online.longlian.app.common.interceptor.OrganizationScopeInterceptor;
import online.longlian.app.common.resolver.UserSessionArgumentResolver;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private final UserSessionArgumentResolver userSessionArgumentResolver;
    private final AdminRoleInterceptor adminRoleInterceptor;
    private final OrganizationScopeInterceptor organizationScopeInterceptor;
    private final CaptchaInterceptor captchaInterceptor;

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(userSessionArgumentResolver);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(adminRoleInterceptor);
        registry.addInterceptor(organizationScopeInterceptor);
        registry.addInterceptor(captchaInterceptor);
    }
}
