package online.longlian.app.common.config;

import online.longlian.app.common.resolver.UserSessionArgumentResolver;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.ByteArrayHttpMessageConverter;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class WebMvcConfigTest {

    @Test
    void shouldMoveJacksonConverterBeforeStringConverterWhileKeepingByteArrayFirst() {
        ByteArrayHttpMessageConverter byteArray = new ByteArrayHttpMessageConverter();
        StringHttpMessageConverter stringConverter = new StringHttpMessageConverter();
        MappingJackson2HttpMessageConverter jacksonConverter = new MappingJackson2HttpMessageConverter();
        List<HttpMessageConverter<?>> converters = new ArrayList<>(List.of(
                byteArray,
                stringConverter,
                jacksonConverter
        ));

        new WebMvcConfig(null, null, null).extendMessageConverters(converters);

        assertThat(converters).containsExactly(byteArray, jacksonConverter, stringConverter);
    }

    @Test
    void shouldKeepOrderWhenJacksonAlreadyPrecedesStringConverter() {
        MappingJackson2HttpMessageConverter jacksonConverter = new MappingJackson2HttpMessageConverter();
        StringHttpMessageConverter stringConverter = new StringHttpMessageConverter();
        List<HttpMessageConverter<?>> converters = new ArrayList<>(List.of(
                jacksonConverter,
                stringConverter
        ));

        new WebMvcConfig(null, null, null).extendMessageConverters(converters);

        assertThat(converters).containsExactly(jacksonConverter, stringConverter);
    }

    @Test
    void shouldRegisterSessionResolver() {
        List<HandlerMethodArgumentResolver> resolvers = new ArrayList<>();
        UserSessionArgumentResolver resolver = mock(UserSessionArgumentResolver.class);

        new WebMvcConfig(resolver, null, null).addArgumentResolvers(resolvers);

        assertThat(resolvers).containsExactly(resolver);
    }

    @Test
    void shouldLeaveConvertersUnchangedWhenStringOrJacksonConverterIsMissing() {
        List<HttpMessageConverter<?>> empty = new ArrayList<>();
        new WebMvcConfig(null, null, null).extendMessageConverters(empty);
        assertThat(empty).isEmpty();

        StringHttpMessageConverter stringOnly = new StringHttpMessageConverter();
        List<HttpMessageConverter<?>> onlyString = new ArrayList<>(List.of(stringOnly));
        new WebMvcConfig(null, null, null).extendMessageConverters(onlyString);
        assertThat(onlyString).containsExactly(stringOnly);
    }
}
