package online.longlian.app.common.filter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletInputStream;
import online.longlian.app.common.config.JacksonConfig;
import online.longlian.app.common.constants.OpenApiConstants;
import online.longlian.app.common.properties.OpenApiProperties;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.common.util.Sha256Util;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class OpenApiRequestBodyCachingFilterTest {

    private final ObjectMapper objectMapper = JacksonConfig.createObjectMapper();

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void shouldSkipUnauthenticatedRequestsWithoutReadingBody() throws Exception {
        OpenApiProperties props = new OpenApiProperties();
        props.setMaxRequestBodyBytes(16);
        OpenApiRequestBodyCachingFilter filter = new OpenApiRequestBodyCachingFilter(props, objectMapper);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/open/v1/projects");
        request.setServletPath("/open/v1/projects");
        request.setContent("x".repeat(1024).getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        assertThat(request.getAttribute(OpenApiConstants.BODY_HASH_ATTRIBUTE)).isNull();
    }

    @Test
    void shouldCacheAndHashValidAuthenticatedWriteBody() throws Exception {
        authenticateOpenApi();
        OpenApiProperties props = new OpenApiProperties();
        props.setMaxRequestBodyBytes(64);
        OpenApiRequestBodyCachingFilter filter = new OpenApiRequestBodyCachingFilter(props, objectMapper);

        byte[] payload = "{\"title\":\"白箱\"}".getBytes(StandardCharsets.UTF_8);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/open/v1/projects");
        request.setServletPath("/open/v1/projects");
        request.setContent(payload);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertThat(request.getAttribute(OpenApiConstants.BODY_HASH_ATTRIBUTE))
                .isEqualTo(Sha256Util.sha256Hex(payload));
        assertThat(chain.getRequest()).isInstanceOf(OpenApiCachedBodyRequestWrapper.class);
        assertThat(chain.getRequest().getInputStream().readAllBytes()).isEqualTo(payload);
    }

    @Test
    void shouldRejectWhenContentLengthExceedsLimit() throws Exception {
        authenticateOpenApi();
        OpenApiProperties props = new OpenApiProperties();
        props.setMaxRequestBodyBytes(16);
        OpenApiRequestBodyCachingFilter filter = new OpenApiRequestBodyCachingFilter(props, objectMapper);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/open/v1/projects");
        request.setServletPath("/open/v1/projects");
        request.setContent("a".repeat(32).getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verifyNoInteractions(chain);
        JsonNode json = objectMapper.readTree(response.getContentAsString());
        assertThat(json.get("code").asInt()).isEqualTo(ResultCode.PARAM_ERROR.getCode());
    }

    @Test
    void shouldRejectOversizedChunkedStreamWithoutContentLength() throws Exception {
        authenticateOpenApi();
        OpenApiProperties props = new OpenApiProperties();
        props.setMaxRequestBodyBytes(16);
        OpenApiRequestBodyCachingFilter filter = new OpenApiRequestBodyCachingFilter(props, objectMapper);

        byte[] oversized = "b".repeat(17).getBytes(StandardCharsets.UTF_8);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/open/v1/projects") {
            @Override
            public long getContentLengthLong() {
                return -1L;
            }

            @Override
            public ServletInputStream getInputStream() {
                return new OpenApiCachedBodyRequestWrapper(this, oversized).getInputStream();
            }
        };
        request.setServletPath("/open/v1/projects");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verifyNoInteractions(chain);
        JsonNode json = objectMapper.readTree(response.getContentAsString());
        assertThat(json.get("code").asInt()).isEqualTo(ResultCode.PARAM_ERROR.getCode());
    }

    @Test
    void shouldNotFilterGetOrNonOpenPaths() throws Exception {
        OpenApiProperties props = new OpenApiProperties();
        OpenApiRequestBodyCachingFilter filter = new OpenApiRequestBodyCachingFilter(props, objectMapper);

        MockHttpServletRequest getReq = new MockHttpServletRequest("GET", "/open/v1/projects");
        getReq.setServletPath("/open/v1/projects");
        assertThat(filter.shouldNotFilter(getReq)).isTrue();

        MockHttpServletRequest appReq = new MockHttpServletRequest("POST", "/app/projects");
        appReq.setServletPath("/app/projects");
        assertThat(filter.shouldNotFilter(appReq)).isTrue();
    }

    private static void authenticateOpenApi() {
        OpenApiPrincipal principal = new OpenApiPrincipal(1L, 10L, 100L);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, List.of()));
    }
}
