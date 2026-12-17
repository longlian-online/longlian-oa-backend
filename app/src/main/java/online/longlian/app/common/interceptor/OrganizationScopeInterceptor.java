package online.longlian.app.common.interceptor;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import online.longlian.app.common.annotation.RequireOrgOwner;
import online.longlian.app.common.annotation.RequireOrgPermission;
import online.longlian.app.common.annotation.UserSession;
import online.longlian.app.common.annotation.UserSessionDeclarations;
import online.longlian.app.common.constants.CommonConstants;
import online.longlian.app.common.enumeration.AccessMode;
import online.longlian.app.common.enumeration.OrgPermission;
import online.longlian.app.common.enumeration.OrganizationDeclaration;
import online.longlian.app.common.enumeration.OrganizationRole;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.metrics.ApiResultMetrics;
import online.longlian.app.common.result.Result;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.security.OrganizationScope;
import online.longlian.app.common.security.UserDetailImpl;
import online.longlian.app.pojo.entity.OrganizationMember;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.app.service.rbac.OrgRbacService;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrganizationScopeInterceptor implements HandlerInterceptor {

    public static final String ORG_ID_HEADER = "X-Org-Id";
    public static final String SCOPE_ATTRIBUTE = OrganizationScopeInterceptor.class.getName() + ".SCOPE";

    private final OrganizationMembershipService organizationMembershipService;
    private final OrgRbacService orgRbacService;
    private final ApiResultMetrics apiResultMetrics;
    private final ObjectMapper objectMapper;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }
        AuthRequirement authRequirement;
        try {
            authRequirement = resolveAuthRequirement(handlerMethod);
        } catch (AppException e) {
            writeFailure(request, response, Result.fail(e.getCode(), e.getMsg()));
            return false;
        }

        List<UserSession> declarations = UserSessionDeclarations.of(handlerMethod.getMethod());
        if (declarations.isEmpty()) {
            if (authRequirement.requiresAuthorization()) {
                writeFailure(request, response, Result.fail(ResultCode.UNAUTHORIZED_OPERATION));
                return false;
            }
            return true;
        }
        if (declarations.size() != 1 || declarations.get(0).value() != OrganizationDeclaration.REQUIRED) {
            if (declarations.size() != 1) {
                writeFailure(request, response, Result.fail(ResultCode.OPERATION_FAIL.getCode(), "组织声明重复"));
                return false;
            }
            if (authRequirement.requiresAuthorization()) {
                writeFailure(request, response, Result.fail(ResultCode.UNAUTHORIZED_OPERATION));
                return false;
            }
            return true;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication != null && authentication.getPrincipal() instanceof UserDetailImpl user)) {
            writeFailure(request, response, Result.fail(ResultCode.OPERATION_FAIL.getCode(), "组织不能为空"));
            return false;
        }
        String header = request.getHeader(ORG_ID_HEADER);
        if (header == null) {
            writeFailure(request, response, Result.fail(ResultCode.OPERATION_FAIL.getCode(), "组织不能为空"));
            return false;
        }
        try {
            long orgId = parseOrgId(header);
            OrganizationMember member = organizationMembershipService.requireEnabledMember(user.getId(), orgId);
            OrganizationRole.fromValue(member.getOrgRole());

            OrganizationScope scope = new OrganizationScope(
                    member.getOrgId(), member.getId(), user.getId(), member.getOrgRole(), AccessMode.USER_SESSION);

            if (!isAuthorized(member, scope, authRequirement)) {
                writeFailure(request, response, Result.fail(ResultCode.UNAUTHORIZED_OPERATION));
                return false;
            }

            request.setAttribute(SCOPE_ATTRIBUTE, scope);
            return true;
        } catch (AppException e) {
            writeFailure(request, response, Result.fail(e.getCode(), e.getMsg()));
            return false;
        } catch (DataAccessException e) {
            log.error("组织作用域查询失败 | type={}", e.getClass().getName());
            writeFailure(request, response, Result.fail(ResultCode.FAIL));
            return false;
        }
    }

    private AuthRequirement resolveAuthRequirement(HandlerMethod handlerMethod) {
        Method method = handlerMethod.getMethod();
        boolean methodOwner = AnnotatedElementUtils.hasAnnotation(method, RequireOrgOwner.class);
        RequireOrgPermission methodPerm = AnnotatedElementUtils.findMergedAnnotation(method, RequireOrgPermission.class);
        if (methodOwner && methodPerm != null) {
            throw new AppException(ResultCode.OPERATION_FAIL, "接口不能同时声明组织所有者与组织权限校验");
        }
        if (methodOwner) {
            return AuthRequirement.forOwner();
        }
        if (methodPerm != null) {
            return AuthRequirement.permissions(methodPerm.value());
        }

        Class<?> beanType = handlerMethod.getBeanType();
        boolean classOwner = AnnotatedElementUtils.hasAnnotation(beanType, RequireOrgOwner.class);
        RequireOrgPermission classPerm = AnnotatedElementUtils.findMergedAnnotation(beanType, RequireOrgPermission.class);
        if (classOwner && classPerm != null) {
            throw new AppException(ResultCode.OPERATION_FAIL, "控制器不能同时声明组织所有者与组织权限校验");
        }
        if (classOwner) {
            return AuthRequirement.forOwner();
        }
        if (classPerm != null) {
            return AuthRequirement.permissions(classPerm.value());
        }
        return AuthRequirement.NONE;
    }

    private boolean isAuthorized(OrganizationMember member, OrganizationScope scope, AuthRequirement requirement) {
        if (!requirement.requiresAuthorization()) {
            return true;
        }
        if (requirement.ownerOnly()) {
            return orgRbacService.isOwner(member);
        }
        return orgRbacService.hasAnyPermission(scope, requirement.permissions());
    }

    private long parseOrgId(String header) {
        String trimmed = header.trim();
        if (trimmed.isEmpty()) {
            throw new AppException(ResultCode.OPERATION_FAIL, "组织不能为空");
        }
        if (!trimmed.matches("[0-9]+")) {
            throw new AppException(ResultCode.OPERATION_FAIL, "组织ID不合法");
        }
        try {
            long orgId = Long.parseLong(trimmed);
            if (orgId <= 0) {
                throw new AppException(ResultCode.OPERATION_FAIL, "组织ID不合法");
            }
            return orgId;
        } catch (NumberFormatException e) {
            throw new AppException(ResultCode.OPERATION_FAIL, "组织ID不合法");
        }
    }

    private void writeFailure(HttpServletRequest request, HttpServletResponse response, Result<?> result) throws IOException {
        SecurityContextHolder.clearContext();
        if (response.isCommitted()) {
            return;
        }
        apiResultMetrics.record(request, result.getCode());
        response.setStatus(HttpStatus.OK.value());
        response.setContentType(CommonConstants.CONTENT_TYPE);
        response.getWriter().write(objectMapper.writeValueAsString(result));
    }

    private record AuthRequirement(boolean ownerOnly, List<OrgPermission> permissions) {
        private static final AuthRequirement NONE = new AuthRequirement(false, List.of());

        private static AuthRequirement forOwner() {
            return new AuthRequirement(true, List.of());
        }

        private static AuthRequirement permissions(OrgPermission[] permissions) {
            if (permissions == null || permissions.length == 0) {
                throw new AppException(ResultCode.OPERATION_FAIL, "权限声明不能为空");
            }
            return new AuthRequirement(false, Arrays.asList(permissions));
        }

        private boolean requiresAuthorization() {
            return ownerOnly || !permissions.isEmpty();
        }
    }
}
