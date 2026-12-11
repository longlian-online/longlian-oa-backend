package online.longlian.app.common.interceptor;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.annotation.RequireAdminRole;
import online.longlian.app.common.constants.CommonConstants;
import online.longlian.app.common.enumeration.AdminRole;
import online.longlian.app.common.enumeration.AdminRolePolicy;
import online.longlian.app.common.metrics.ApiResultMetrics;
import online.longlian.app.common.result.Result;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.security.AdminUserDetails;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;

/**
 * 校验平台系统管理端（/admin/**）控制器上的 {@link RequireAdminRole} 注解。
 */
@Component
@RequiredArgsConstructor
public class AdminRoleInterceptor implements HandlerInterceptor {

    private final ApiResultMetrics apiResultMetrics;
    private final ObjectMapper objectMapper;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }
        AdminRolePolicy policy = resolvePolicy(handlerMethod);
        if (policy == null || policy == AdminRolePolicy.PUBLIC) {
            return true;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof AdminUserDetails admin)) {
            writeUnauthorized(request, response);
            return false;
        }
        if (policy == AdminRolePolicy.ROOT_ONLY && !AdminRole.ROOT.getValue().equals(admin.getRole())) {
            writeUnauthorized(request, response);
            return false;
        }
        return true;
    }

    private AdminRolePolicy resolvePolicy(HandlerMethod handlerMethod) {
        RequireAdminRole methodAnnotation = AnnotatedElementUtils.findMergedAnnotation(
                handlerMethod.getMethod(), RequireAdminRole.class);
        if (methodAnnotation != null) {
            return methodAnnotation.value();
        }
        RequireAdminRole classAnnotation = AnnotatedElementUtils.findMergedAnnotation(
                handlerMethod.getBeanType(), RequireAdminRole.class);
        return classAnnotation != null ? classAnnotation.value() : null;
    }

    private void writeUnauthorized(HttpServletRequest request, HttpServletResponse response) throws IOException {
        SecurityContextHolder.clearContext();
        if (response.isCommitted()) {
            return;
        }
        Result<?> result = Result.fail(ResultCode.UNAUTHORIZED_OPERATION);
        apiResultMetrics.record(request, result.getCode());
        response.setStatus(HttpStatus.OK.value());
        response.setContentType(CommonConstants.CONTENT_TYPE);
        response.getWriter().write(objectMapper.writeValueAsString(result));
    }
}
