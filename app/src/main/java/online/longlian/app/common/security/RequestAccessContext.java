package online.longlian.app.common.security;

import online.longlian.app.common.enumeration.AccessMode;
import online.longlian.app.common.interceptor.OrganizationScopeInterceptor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/**
 * 读取当前请求线程的访问来源与组织作用域快照。
 */
public final class RequestAccessContext {

    private RequestAccessContext() {
    }

    public static AccessMode currentAccessMode() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof OpenApiPrincipal) {
            return AccessMode.OPEN_API;
        }
        return AccessMode.USER_SESSION;
    }

    public static boolean isOpenApi() {
        return currentAccessMode() == AccessMode.OPEN_API;
    }

    public static OrganizationScope currentOrganizationScope() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return null;
        }
        Object scope = attributes.getAttribute(
                OrganizationScopeInterceptor.SCOPE_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
        return scope instanceof OrganizationScope organizationScope ? organizationScope : null;
    }
}
