package online.longlian.app.common.interceptor;

import online.longlian.app.common.enumeration.OrganizationRole;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import online.longlian.app.common.annotation.UserSession;
import online.longlian.app.common.annotation.UserSessionDeclarations;
import online.longlian.app.common.constants.CommonConstants;
import online.longlian.app.common.enumeration.OrganizationDeclaration;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.metrics.ApiResultMetrics;
import online.longlian.app.common.result.Result;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.security.OrganizationScope;
import online.longlian.app.common.security.UserDetailImpl;
import online.longlian.app.pojo.entity.OrganizationMember;
import online.longlian.app.service.organization.OrganizationMembershipService;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrganizationScopeInterceptor implements HandlerInterceptor {

    public static final String ORG_ID_HEADER = "X-Org-Id";
    public static final String SCOPE_ATTRIBUTE = OrganizationScopeInterceptor.class.getName() + ".SCOPE";

    private final OrganizationMembershipService organizationMembershipService;
    private final ApiResultMetrics apiResultMetrics;
    private final ObjectMapper objectMapper;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }
        List<UserSession> declarations = UserSessionDeclarations.of(handlerMethod.getMethod());
        if (declarations.isEmpty()) {
            return true;
        }
        if (declarations.size() != 1 || declarations.get(0).value() != OrganizationDeclaration.REQUIRED) {
            if (declarations.size() != 1) {
                SecurityContextHolder.clearContext();
                writeFailure(request, response, Result.fail(ResultCode.OPERATION_FAIL.getCode(), "组织声明重复"));
                return false;
            }
            return true;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication != null && authentication.getPrincipal() instanceof UserDetailImpl user)) {
            SecurityContextHolder.clearContext();
            writeFailure(request, response, Result.fail(ResultCode.OPERATION_FAIL.getCode(), "组织不能为空"));
            return false;
        }
        String header = request.getHeader(ORG_ID_HEADER);
        if (header == null) {
            SecurityContextHolder.clearContext();
            writeFailure(request, response, Result.fail(ResultCode.OPERATION_FAIL.getCode(), "组织不能为空"));
            return false;
        }
        try {
            long orgId = parseOrgId(header);
            OrganizationMember member = organizationMembershipService.requireEnabledMember(user.getId(), orgId);
            OrganizationRole.fromValue(member.getOrgRole());
            // 替换而不是追加：登录缓存里的旧角色不能跟到这次声明的组织。
            // 组织管理接口只声明 ORG_ADMIN。所有者要沿用这些接口，同时保留 ORG_OWNER 供角色调整单独校验。
            UsernamePasswordAuthenticationToken replaced = new UsernamePasswordAuthenticationToken(
                    user,
                    authentication.getCredentials(),
                    OrganizationRole.ORG_OWNER.name().equals(member.getOrgRole())
                            ? List.of(new SimpleGrantedAuthority("ROLE_" + member.getOrgRole()),
                                    new SimpleGrantedAuthority("ROLE_" + OrganizationRole.ORG_ADMIN.name()))
                            : List.of(new SimpleGrantedAuthority("ROLE_" + member.getOrgRole())));
            SecurityContextHolder.getContext().setAuthentication(replaced);
            request.setAttribute(SCOPE_ATTRIBUTE,
                    new OrganizationScope(member.getOrgId(), member.getId(), member.getOrgRole()));
            return true;
        } catch (AppException e) {
            SecurityContextHolder.clearContext();
            writeFailure(request, response, Result.fail(e.getCode(), e.getMsg()));
            return false;
        } catch (DataAccessException e) {
            SecurityContextHolder.clearContext();
            log.error("组织作用域查询失败 | type={}", e.getClass().getName());
            writeFailure(request, response, Result.fail(ResultCode.FAIL));
            return false;
        }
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
        if (response.isCommitted()) {
            return;
        }
        apiResultMetrics.record(request, result.getCode());
        response.setStatus(HttpStatus.OK.value());
        response.setContentType(CommonConstants.CONTENT_TYPE);
        response.getWriter().write(objectMapper.writeValueAsString(result));
    }
}
