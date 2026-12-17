package online.longlian.app.common.interceptor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import online.longlian.app.common.annotation.RequireOrgOwner;
import online.longlian.app.common.annotation.RequireOrgPermission;
import online.longlian.app.common.enumeration.OrgPermission;
import online.longlian.app.common.annotation.UserSession;
import online.longlian.app.common.config.JacksonConfig;
import online.longlian.app.common.enumeration.OrganizationDeclaration;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.metrics.ApiResultMetrics;
import online.longlian.app.common.metrics.ResultMetricCapture;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.resolver.SessionContext;
import online.longlian.app.common.security.AdminUserDetails;
import online.longlian.app.common.security.OrganizationScope;
import online.longlian.app.common.security.UserDetailImpl;
import online.longlian.app.pojo.entity.OrganizationMember;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.app.service.rbac.OrgRbacService;
import online.longlian.common.enumeration.Status;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrganizationScopeInterceptorTest {

    @Mock
    private OrganizationMembershipService organizationMembershipService;
    @Mock
    private OrgRbacService orgRbacService;

    private final ObjectMapper objectMapper = JacksonConfig.createObjectMapper();
    private OrganizationScopeInterceptor interceptor;
    private ResultMetricCapture capture;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        capture = ResultMetricCapture.open();
        interceptor = new OrganizationScopeInterceptor(organizationMembershipService, orgRbacService, capture.metrics(), objectMapper);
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
    void shouldAttachScopeWithoutTouchingRbacWhenMethodHasNoOrgPermissionAnnotation() throws Exception {
        UserDetailImpl user = user(1L);
        UsernamePasswordAuthenticationToken incoming = new UsernamePasswordAuthenticationToken(
                user, "credential", List.of(new SimpleGrantedAuthority("ROLE_USER")));
        SecurityContextHolder.getContext().setAuthentication(incoming);
        request.addHeader(OrganizationScopeInterceptor.ORG_ID_HEADER, "12");
        when(organizationMembershipService.requireEnabledMember(1L, 12L)).thenReturn(
                OrganizationMember.builder().id(9L).orgId(12L).userId(1L).orgRole("ORG_USER").status(Status.ENABLED).build());

        assertThat(interceptor.preHandle(request, response, handler("required", SessionContext.class))).isTrue();

        assertThat(request.getAttribute(OrganizationScopeInterceptor.SCOPE_ATTRIBUTE))
                .isEqualTo(new OrganizationScope(12L, 9L, "ORG_USER"));
        verifyNoInteractions(orgRbacService);
        assertThat(capture.isEmpty()).isTrue();
    }

    @Test
    void shouldAllowWhenMemberHasRequiredOrgPermission() throws Exception {
        authenticateUser();
        request.addHeader(OrganizationScopeInterceptor.ORG_ID_HEADER, "12");
        OrganizationMember member = OrganizationMember.builder()
                .id(9L).orgId(12L).userId(1L).orgRole("ORG_USER").status(Status.ENABLED).build();
        when(organizationMembershipService.requireEnabledMember(1L, 12L)).thenReturn(member);
        when(orgRbacService.hasAnyPermission(any(OrganizationScope.class), eq(List.of(OrgPermission.PROJECTS)))).thenReturn(true);

        assertThat(interceptor.preHandle(request, response, handler("withPermission", SessionContext.class))).isTrue();
        assertThat(request.getAttribute(OrganizationScopeInterceptor.SCOPE_ATTRIBUTE))
                .isEqualTo(new OrganizationScope(12L, 9L, "ORG_USER"));
    }

    @Test
    void shouldDenyWhenMemberLacksRequiredOrgPermission() throws Exception {
        authenticateUser();
        request.addHeader(OrganizationScopeInterceptor.ORG_ID_HEADER, "12");
        OrganizationMember member = OrganizationMember.builder()
                .id(9L).orgId(12L).userId(1L).orgRole("ORG_USER").status(Status.ENABLED).build();
        when(organizationMembershipService.requireEnabledMember(1L, 12L)).thenReturn(member);
        when(orgRbacService.hasAnyPermission(any(OrganizationScope.class), eq(List.of(OrgPermission.PROJECTS)))).thenReturn(false);

        assertThat(interceptor.preHandle(request, response, handler("withPermission", SessionContext.class))).isFalse();
        assertThat(readBody().get("code").asInt()).isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());
    }

    @Test
    void shouldEnforceRequireOrgOwner() throws Exception {
        authenticateUser();
        request.addHeader(OrganizationScopeInterceptor.ORG_ID_HEADER, "12");
        OrganizationMember member = OrganizationMember.builder()
                .id(9L).orgId(12L).userId(1L).orgRole("ORG_USER").status(Status.ENABLED).build();
        when(organizationMembershipService.requireEnabledMember(1L, 12L)).thenReturn(member);
        when(orgRbacService.isOwner(member)).thenReturn(false);

        assertThat(interceptor.preHandle(request, response, handler("ownerOnly", SessionContext.class))).isFalse();
        assertThat(readBody().get("code").asInt()).isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());
    }

    @Test
    void shouldRejectMisconfiguredOrgRbacAnnotations() throws Exception {
        assertThat(interceptor.preHandle(request, response, handler("conflictingMethod", SessionContext.class))).isFalse();
        assertThat(readBody().get("code").asInt()).isEqualTo(ResultCode.OPERATION_FAIL.getCode());

        response = new MockHttpServletResponse();
        assertThat(interceptor.preHandle(request, response, handler("emptyPermission", SessionContext.class))).isFalse();
        assertThat(readBody().get("code").asInt()).isEqualTo(ResultCode.OPERATION_FAIL.getCode());

        response = new MockHttpServletResponse();
        assertThat(interceptor.preHandle(request, response, handler("permissionWithoutSession"))).isFalse();
        assertThat(readBody().get("code").asInt()).isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());

        response = new MockHttpServletResponse();
        assertThat(interceptor.preHandle(request, response, handler("permissionWithNoneSession", SessionContext.class))).isFalse();
        assertThat(readBody().get("code").asInt()).isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());

        response = new MockHttpServletResponse();
        HandlerMethod badClassHandler = new HandlerMethod(
                new ConflictingClassSample(), ConflictingClassSample.class.getMethod("endpoint", SessionContext.class));
        assertThat(interceptor.preHandle(request, response, badClassHandler)).isFalse();
        assertThat(readBody().get("code").asInt()).isEqualTo(ResultCode.OPERATION_FAIL.getCode());
    }

    @Test
    void shouldRejectMissingHeaderWhenMethodRequiresOrganization() throws Exception {
        authenticateUser();

        assertThat(interceptor.preHandle(request, response, handler("required", SessionContext.class))).isFalse();

        verifyNoInteractions(organizationMembershipService);
        assertThat(readBody().get("code").asInt())
                .isEqualTo(ResultCode.OPERATION_FAIL.getCode());
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(capture.count(ResultCode.OPERATION_FAIL.getCode(), ApiResultMetrics.UNMATCHED_ROUTE)).isEqualTo(1);
        assertThat(capture.count(ResultCode.FAIL.getCode(), ApiResultMetrics.UNMATCHED_ROUTE)).isZero();
    }

    @Test
    void shouldIgnoreHeaderWhenMethodDeclaresNone() throws Exception {
        UsernamePasswordAuthenticationToken incoming = authentication();
        SecurityContextHolder.getContext().setAuthentication(incoming);
        request.addHeader(OrganizationScopeInterceptor.ORG_ID_HEADER, "abc");

        assertThat(interceptor.preHandle(request, response, handler("none", SessionContext.class))).isTrue();

        verifyNoInteractions(organizationMembershipService);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isSameAs(incoming);
    }

    @Test
    void shouldIgnoreHeaderWhenHandlerHasNoDeclaration() throws Exception {
        UsernamePasswordAuthenticationToken incoming = new UsernamePasswordAuthenticationToken(
                AdminUserDetails.from(1L, "admin", "normal"), null,
                AdminUserDetails.from(1L, "admin", "normal").getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(incoming);
        request.addHeader(OrganizationScopeInterceptor.ORG_ID_HEADER, "abc");

        assertThat(interceptor.preHandle(request, response, handler("undecorated"))).isTrue();

        verifyNoInteractions(organizationMembershipService);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isSameAs(incoming);
    }

    @Test
    void shouldRejectBlankAbcAndZeroHeaders() throws Exception {
        for (String header : List.of("   ", "abc", "0")) {
            request = new MockHttpServletRequest();
            response = new MockHttpServletResponse();
            request.addHeader(OrganizationScopeInterceptor.ORG_ID_HEADER, header);
            SecurityContextHolder.getContext().setAuthentication(authentication());

            assertThat(interceptor.preHandle(request, response, handler("required", SessionContext.class))).isFalse();
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(readBody().get("code").asInt())
                    .isEqualTo(ResultCode.OPERATION_FAIL.getCode());
        }
        verifyNoInteractions(organizationMembershipService);
    }

    @Test
    void shouldClearSecurityContextWhenMembershipRejected() throws Exception {
        authenticateUser();
        request.addHeader(OrganizationScopeInterceptor.ORG_ID_HEADER, "8");
        when(organizationMembershipService.requireEnabledMember(1L, 8L))
                .thenThrow(new AppException(ResultCode.OPERATION_FAIL, "您不是该组织成员"));

        assertThat(interceptor.preHandle(request, response, handler("required", SessionContext.class))).isFalse();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(readBody().get("code").asInt())
                .isEqualTo(ResultCode.OPERATION_FAIL.getCode());
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void shouldRejectInvalidOrgRole() throws Exception {
        authenticateUser();
        request.addHeader(OrganizationScopeInterceptor.ORG_ID_HEADER, "8");
        when(organizationMembershipService.requireEnabledMember(1L, 8L)).thenReturn(
                OrganizationMember.builder().id(9L).orgId(8L).userId(1L).orgRole("INVALID").status(Status.ENABLED).build());

        assertThat(interceptor.preHandle(request, response, handler("required", SessionContext.class))).isFalse();

        assertThat(readBody().get("code").asInt())
                .isEqualTo(ResultCode.OPERATION_FAIL.getCode());
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void shouldFailWhenMembershipQueryHitsTheDatabase() throws Exception {
        authenticateUser();
        request.addHeader(OrganizationScopeInterceptor.ORG_ID_HEADER, "8");
        when(organizationMembershipService.requireEnabledMember(1L, 8L))
                .thenThrow(new DataRetrievalFailureException("db"));

        assertThat(interceptor.preHandle(request, response, handler("required", SessionContext.class))).isFalse();

        assertThat(readBody().get("code").asInt())
                .isEqualTo(ResultCode.FAIL.getCode());
        assertThat(capture.count(ResultCode.FAIL.getCode(), ApiResultMetrics.UNMATCHED_ROUTE)).isEqualTo(1);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void shouldRejectOrgIdThatOverflowsLong() throws Exception {
        authenticateUser();
        request.addHeader(OrganizationScopeInterceptor.ORG_ID_HEADER, "9".repeat(30));

        assertThat(interceptor.preHandle(request, response, handler("required", SessionContext.class))).isFalse();

        verifyNoInteractions(organizationMembershipService);
        assertThat(readBody().get("code").asInt())
                .isEqualTo(ResultCode.OPERATION_FAIL.getCode());
    }

    @Test
    void shouldLeaveCommittedResponseUntouched() throws Exception {
        authenticateUser();
        request.addHeader(OrganizationScopeInterceptor.ORG_ID_HEADER, " ");
        response.getWriter().write("already");
        response.flushBuffer();

        assertThat(interceptor.preHandle(request, response, handler("required", SessionContext.class))).isFalse();

        assertThat(response.getContentAsString()).isEqualTo("already");
        assertThat(capture.isEmpty()).isTrue();
    }

    @Test
    void shouldRejectDuplicateDeclarations() throws Exception {
        authenticateUser();

        assertThat(interceptor.preHandle(request, response, handler("duplicate", SessionContext.class))).isFalse();

        verifyNoInteractions(organizationMembershipService);
        assertThat(readBody().get("msg").asText()).contains("组织声明重复");
    }

    @Test
    void shouldIgnoreRequestWhenHandlerIsNotAMethod() throws Exception {
        assertThat(interceptor.preHandle(request, response, new Object())).isTrue();

        verifyNoInteractions(organizationMembershipService);
    }

    @Test
    void shouldRejectWhenAuthenticatedPrincipalIsNotAUser() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("anonymous", null, List.of()));
        request.addHeader(OrganizationScopeInterceptor.ORG_ID_HEADER, "12");

        assertThat(interceptor.preHandle(request, response, handler("required", SessionContext.class))).isFalse();

        verifyNoInteractions(organizationMembershipService);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(readBody().get("msg").asText()).contains("组织不能为空");
    }

    private JsonNode readBody() throws Exception {
        JsonNode body = objectMapper.readTree(response.getContentAsString());
        assertThat(body.has("data")).isTrue();
        assertThat(body.get("data").isNull()).isTrue();
        return body;
    }

    private void authenticateUser() {
        SecurityContextHolder.getContext().setAuthentication(authentication());
    }

    private UsernamePasswordAuthenticationToken authentication() {
        return new UsernamePasswordAuthenticationToken(
                user(1L), null, List.of(new SimpleGrantedAuthority("ROLE_ORG_ADMIN")));
    }

    private UserDetailImpl user(long id) {
        return UserDetailImpl.builder().id(id).username("user").status(Status.ENABLED).build();
    }

    private HandlerMethod handler(String name, Class<?>... parameterTypes) throws NoSuchMethodException {
        return new HandlerMethod(new Sample(), Sample.class.getMethod(name, parameterTypes));
    }

    public static class Sample {

        @UserSession(OrganizationDeclaration.REQUIRED)
        public void required(SessionContext session) {
        }

        @RequireOrgPermission(OrgPermission.PROJECTS)
        @UserSession(OrganizationDeclaration.REQUIRED)
        public void withPermission(SessionContext session) {
        }

        @RequireOrgOwner
        @UserSession(OrganizationDeclaration.REQUIRED)
        public void ownerOnly(SessionContext session) {
        }

        @RequireOrgOwner
        @RequireOrgPermission(OrgPermission.PROJECTS)
        @UserSession(OrganizationDeclaration.REQUIRED)
        public void conflictingMethod(SessionContext session) {
        }

        @RequireOrgPermission({})
        @UserSession(OrganizationDeclaration.REQUIRED)
        public void emptyPermission(SessionContext session) {
        }

        @RequireOrgPermission(OrgPermission.PROJECTS)
        public void permissionWithoutSession() {
        }

        @RequireOrgPermission(OrgPermission.PROJECTS)
        @UserSession(OrganizationDeclaration.NONE)
        public void permissionWithNoneSession(SessionContext session) {
        }

        @UserSession(OrganizationDeclaration.NONE)
        public void none(SessionContext session) {
        }

        public void undecorated() {
        }

        @UserSession(OrganizationDeclaration.NONE)
        public void duplicate(@UserSession(OrganizationDeclaration.REQUIRED) SessionContext session) {
        }
    }

    @RequireOrgOwner
    @RequireOrgPermission(OrgPermission.PROJECTS)
    public static class ConflictingClassSample {
        @UserSession(OrganizationDeclaration.REQUIRED)
        public void endpoint(SessionContext session) {
        }
    }
}
