package online.longlian.app.common.security;

import online.longlian.app.common.enumeration.AccessMode;
import online.longlian.app.common.enumeration.OrgPermission;
import online.longlian.app.common.interceptor.OrganizationScopeInterceptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class RequestAccessContextTest {

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void shouldIdentifyOpenApiAndUserSessionModes() {
        assertThat(RequestAccessContext.currentAccessMode()).isEqualTo(AccessMode.USER_SESSION);
        assertThat(RequestAccessContext.isOpenApi()).isFalse();

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(new OpenApiPrincipal(1L, 2L, 3L), null));
        assertThat(RequestAccessContext.currentAccessMode()).isEqualTo(AccessMode.OPEN_API);
        assertThat(RequestAccessContext.isOpenApi()).isTrue();
    }

    @Test
    void shouldReadOrganizationScopeAndCachePermissionsWithinRequest() {
        assertThat(RequestAccessContext.currentOrganizationScope()).isNull();

        MockHttpServletRequest request = new MockHttpServletRequest();
        OrganizationScope scope = new OrganizationScope(10L, 20L, 30L, "ORG_USER", AccessMode.USER_SESSION);
        request.setAttribute(OrganizationScopeInterceptor.SCOPE_ATTRIBUTE, scope);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        assertThat(RequestAccessContext.currentOrganizationScope()).isSameAs(scope);
        assertThat(scope.userId()).isEqualTo(30L);
        assertThat(scope.accessMode()).isEqualTo(AccessMode.USER_SESSION);

        AtomicInteger loadCount = new AtomicInteger();
        Set<OrgPermission> first = scope.resolvePermissions(() -> {
            loadCount.incrementAndGet();
            return Set.of(OrgPermission.PROJECTS);
        });
        Set<OrgPermission> second = scope.resolvePermissions(() -> {
            loadCount.incrementAndGet();
            return Set.of(OrgPermission.MEMBERS);
        });
        assertThat(first).containsExactly(OrgPermission.PROJECTS);
        assertThat(second).containsExactly(OrgPermission.PROJECTS);
        assertThat(loadCount.get()).isEqualTo(1);

        OrganizationScope ownerScope = new OrganizationScope(10L, 21L, 31L, "ORG_OWNER", AccessMode.USER_SESSION);
        assertThat(ownerScope.isOwner()).isTrue();
        assertThat(ownerScope.resolvePermissions(Set::of)).containsAll(Set.of(OrgPermission.values()));
    }
}
