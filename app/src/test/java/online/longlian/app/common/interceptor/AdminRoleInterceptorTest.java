package online.longlian.app.common.interceptor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import online.longlian.app.common.annotation.RequireAdminRole;
import online.longlian.app.common.config.JacksonConfig;
import online.longlian.app.common.enumeration.AdminRolePolicy;
import online.longlian.app.common.metrics.ResultMetricCapture;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.security.AdminUserDetails;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;

import static org.assertj.core.api.Assertions.assertThat;

class AdminRoleInterceptorTest {

    private final ObjectMapper objectMapper = JacksonConfig.createObjectMapper();
    private ResultMetricCapture capture;
    private AdminRoleInterceptor interceptor;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        capture = ResultMetricCapture.open();
        interceptor = new AdminRoleInterceptor(capture.metrics(), objectMapper);
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        capture.close();
    }

    @Test
    void shouldAllowPublicEndpointWithoutAuthentication() throws Exception {
        assertThat(interceptor.preHandle(request, response, handler("publicEndpoint"))).isTrue();
    }

    @Test
    void shouldAllowAnyAdminOnClassLevelPolicyAndDenyNormalOnRootMethodOverride() throws Exception {
        authenticateAdmin("normal");
        assertThat(interceptor.preHandle(request, response, handler("anyAdminEndpoint"))).isTrue();

        assertThat(interceptor.preHandle(request, response, handler("rootOnlyEndpoint"))).isFalse();
        JsonNode body = objectMapper.readTree(response.getContentAsString());
        assertThat(body.get("code").asInt()).isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());
    }

    @Test
    void shouldAllowRootAdminOnRootOnlyEndpoint() throws Exception {
        authenticateAdmin("root");
        assertThat(interceptor.preHandle(request, response, handler("rootOnlyEndpoint"))).isTrue();
    }

    @Test
    void shouldRejectNonAdminPrincipal() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("user", null));
        assertThat(interceptor.preHandle(request, response, handler("anyAdminEndpoint"))).isFalse();
        JsonNode body = objectMapper.readTree(response.getContentAsString());
        assertThat(body.get("code").asInt()).isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());
    }

    private void authenticateAdmin(String role) {
        AdminUserDetails details = AdminUserDetails.from(1L, "admin", role);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities()));
    }

    private HandlerMethod handler(String methodName) throws NoSuchMethodException {
        return new HandlerMethod(new SampleAdminController(), SampleAdminController.class.getMethod(methodName));
    }

    @RequireAdminRole(AdminRolePolicy.ANY_ADMIN)
    public static class SampleAdminController {
        @RequireAdminRole(AdminRolePolicy.PUBLIC)
        public void publicEndpoint() {
        }

        public void anyAdminEndpoint() {
        }

        @RequireAdminRole(AdminRolePolicy.ROOT_ONLY)
        public void rootOnlyEndpoint() {
        }
    }
}
