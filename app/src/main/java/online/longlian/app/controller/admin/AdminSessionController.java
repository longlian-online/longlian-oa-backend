package online.longlian.app.controller.admin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import online.longlian.app.common.annotation.RequireCaptcha;
import online.longlian.app.common.annotation.ResponseMessage;
import online.longlian.app.common.enumeration.CaptchaAction;
import online.longlian.app.common.security.CurrentUserContext;
import online.longlian.app.pojo.bo.admin.AdminLoginParamsBO;
import online.longlian.app.pojo.bo.admin.AdminLoginResultBO;
import online.longlian.app.pojo.bo.admin.AdminLogoutParamsBO;
import online.longlian.app.pojo.dto.admin.AdminLoginDTO;
import online.longlian.app.pojo.dto.common.MfaLoginVerifyDTO;
import online.longlian.app.pojo.vo.admin.AdminLoginVO;
import online.longlian.app.service.auth.admin.AdminSessionService;
import org.springframework.beans.BeanUtils;
import org.springframework.web.bind.annotation.*;

@Slf4j
@Tag(name = "管理员会话接口", description = "管理员会话相关接口")
@RequestMapping("/admin/session")
@RestController
@RequiredArgsConstructor
public class AdminSessionController {

    private final AdminSessionService adminSessionService;
    private final CurrentUserContext currentUserContext;

    @Operation(summary = "管理员登录", description = "使用用户名+密码登录", security = {})
    @PostMapping("")
    @RequireCaptcha(CaptchaAction.ADMIN_LOGIN)
    @ResponseMessage("登录成功")
    public AdminLoginVO login(@RequestBody @Valid AdminLoginDTO dto) {
        AdminLoginResultBO resultBO = adminSessionService.login(
                AdminLoginParamsBO.builder()
                        .username(dto.getUsername())
                        .password(dto.getPassword())
                        .build()
        );
        AdminLoginVO loginVO = new AdminLoginVO();
        BeanUtils.copyProperties(resultBO, loginVO);
        return loginVO;
    }

    @Operation(summary = "完成管理员登录两步验证", description = "校验动态验证码或一次性恢复码并签发管理员令牌", security = {})
    @PostMapping("/mfa/verify")
    @ResponseMessage("登录成功")
    public AdminLoginVO verifyMfa(@RequestBody @Valid MfaLoginVerifyDTO dto) {
        AdminLoginResultBO resultBO = adminSessionService.verifyMfaLogin(
                dto.getChallengeToken(),
                dto.getMethod(),
                dto.getCode()
        );
        AdminLoginVO loginVO = new AdminLoginVO();
        BeanUtils.copyProperties(resultBO, loginVO);
        return loginVO;
    }

    @Operation(summary = "管理员登出")
    @DeleteMapping("")
    @ResponseMessage("登出成功")
    public void logout(HttpServletRequest request) {
        String authHeader = request.getHeader("Authorization");
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return;
        }
        Long adminId = currentUserContext.getAdminId();
        if (adminId == null) {
            return;
        }
        String token = authHeader.substring(7);
        adminSessionService.logout(
                AdminLogoutParamsBO.builder()
                        .adminId(adminId)
                        .token(token)
                        .build()
        );
    }
}
