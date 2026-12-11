package online.longlian.app.common.config;

import online.longlian.app.common.interceptor.AdminRoleInterceptor;
import online.longlian.app.common.interceptor.CaptchaInterceptor;
import online.longlian.app.common.interceptor.OrganizationScopeInterceptor;
import online.longlian.app.common.resolver.UserSessionArgumentResolver;
import org.junit.jupiter.api.Test;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

class WebMvcConfigTest {

    @Test
    void shouldRegisterSessionResolver() {
        List<HandlerMethodArgumentResolver> resolvers = new ArrayList<>();
        UserSessionArgumentResolver resolver = mock(UserSessionArgumentResolver.class);

        new WebMvcConfig(resolver, null, null, null).addArgumentResolvers(resolvers);

        assertThat(resolvers).containsExactly(resolver);
    }

    @Test
    void shouldRegisterOrganizationScopeAndCaptchaInterceptors() {
        AdminRoleInterceptor adminInterceptor = mock(AdminRoleInterceptor.class);
        OrganizationScopeInterceptor orgInterceptor = mock(OrganizationScopeInterceptor.class);
        CaptchaInterceptor captchaInterceptor = mock(CaptchaInterceptor.class);
        InterceptorRegistry registry = mock(InterceptorRegistry.class);

        new WebMvcConfig(null, adminInterceptor, orgInterceptor, captchaInterceptor).addInterceptors(registry);

        var order = inOrder(registry);
        order.verify(registry).addInterceptor(adminInterceptor);
        order.verify(registry).addInterceptor(orgInterceptor);
        order.verify(registry).addInterceptor(captchaInterceptor);
    }
}
