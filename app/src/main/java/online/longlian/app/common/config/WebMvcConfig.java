package online.longlian.app.common.config;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.interceptor.CaptchaInterceptor;
import online.longlian.app.common.interceptor.OrganizationScopeInterceptor;
import online.longlian.app.common.resolver.UserSessionArgumentResolver;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private final UserSessionArgumentResolver userSessionArgumentResolver;
    private final OrganizationScopeInterceptor organizationScopeInterceptor;
    private final CaptchaInterceptor captchaInterceptor;

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(userSessionArgumentResolver);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(organizationScopeInterceptor);
        registry.addInterceptor(captchaInterceptor);
    }

    /**
     * 将 Spring Boot 原生 Jackson 转换器移到 StringHttpMessageConverter 之前，
     * 保证 Controller 直接返回 String 时可经 ResultResponseBodyAdvice 包装为 JSON Result。
     */
    @Override
    public void extendMessageConverters(List<HttpMessageConverter<?>> converters) {
        int stringIndex = -1;
        int jacksonIndex = -1;
        for (int i = 0; i < converters.size(); i++) {
            HttpMessageConverter<?> converter = converters.get(i);
            if (stringIndex < 0 && converter instanceof StringHttpMessageConverter) {
                stringIndex = i;
            }
            if (jacksonIndex < 0 && converter instanceof MappingJackson2HttpMessageConverter) {
                jacksonIndex = i;
            }
        }
        if (stringIndex >= 0 && jacksonIndex > stringIndex) {
            HttpMessageConverter<?> jacksonConverter = converters.remove(jacksonIndex);
            converters.add(stringIndex, jacksonConverter);
        }
    }
}
