package online.longlian.app.controller.app;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import online.longlian.app.common.annotation.RequireCaptcha;
import online.longlian.app.common.annotation.ResponseMessage;
import online.longlian.app.common.annotation.UserSession;
import online.longlian.app.common.enumeration.CaptchaAction;
import online.longlian.app.common.enumeration.OrganizationDeclaration;
import online.longlian.app.common.security.CurrentUserContext;
import online.longlian.app.pojo.bo.common.OTPGenerateContextBO;
import online.longlian.app.pojo.bo.auth.SessionLoginByCodeParamsBO;
import online.longlian.app.pojo.bo.auth.SessionLoginByPwdParamsBO;
import online.longlian.app.pojo.bo.auth.SessionLoginResultBO;
import online.longlian.app.pojo.bo.auth.SessionLogoutParamsBO;
import online.longlian.app.pojo.bo.auth.SessionRefreshResultBO;
import online.longlian.app.pojo.dto.app.EmailCodeDTO;
import online.longlian.app.pojo.dto.app.LoginByCodeDTO;
import online.longlian.app.pojo.dto.app.LoginByPwdDTO;
import online.longlian.app.pojo.dto.app.RefreshSessionDTO;
import online.longlian.app.pojo.dto.common.MfaLoginVerifyDTO;
import online.longlian.app.pojo.vo.app.LoginVO;
import online.longlian.app.pojo.vo.app.SessionRefreshVO;
import online.longlian.app.infra.otp.OTPServiceFactory;
import online.longlian.app.service.auth.session.SessionService;
import online.longlian.common.enumeration.OTPType;
import org.springframework.beans.BeanUtils;
import org.springframework.web.bind.annotation.*;

@Slf4j
@Tag(name = "用户会话接口", description = "用户会话相关接口")
@RequestMapping("/app/session")
@RestController
@RequiredArgsConstructor
public class SessionController {
    private final SessionService sessionService;
    private final OTPServiceFactory otpServiceFactory;
    private final CurrentUserContext currentUserContext;

    @Operation(summary = "密码登录", description = "使用用户名+密码登录", security = {})
    @PostMapping("/pwd")
    @RequireCaptcha(CaptchaAction.APP_LOGIN_PWD)
    @UserSession(OrganizationDeclaration.NONE)
    @ResponseMessage("登录成功")
    public LoginVO loginByPwd(@RequestBody @Valid LoginByPwdDTO loginByPwdDTO) {
        SessionLoginResultBO resultBO = sessionService.loginByPwd(
                SessionLoginByPwdParamsBO.builder()
                        .username(loginByPwdDTO.getUsername())
                        .password(loginByPwdDTO.getPassword())
                        .build()
        );
        LoginVO loginVO = new LoginVO();
        BeanUtils.copyProperties(resultBO, loginVO);
        return loginVO;
    }

    @Operation(summary = "验证码登录", description = "使用邮箱+验证码登录", security = {})
    @PostMapping("/email")
    @RequireCaptcha(CaptchaAction.APP_LOGIN_EMAIL)
    @UserSession(OrganizationDeclaration.NONE)
    @ResponseMessage("登录成功")
    public LoginVO loginByCode(@RequestBody @Valid LoginByCodeDTO loginByCodeDTO) {
        SessionLoginResultBO resultBO = sessionService.loginByCode(
                SessionLoginByCodeParamsBO.builder()
                        .email(loginByCodeDTO.getEmail())
                        .code(loginByCodeDTO.getCode())
                        .build()
        );
        LoginVO loginVO = new LoginVO();
        BeanUtils.copyProperties(resultBO, loginVO);
        return loginVO;
    }

    @Operation(summary = "完成登录两步验证", description = "校验动态验证码或一次性恢复码并签发会话凭证", security = {})
    @PostMapping("/mfa/verify")
    @UserSession(OrganizationDeclaration.NONE)
    @ResponseMessage("登录成功")
    public LoginVO verifyMfa(@RequestBody @Valid MfaLoginVerifyDTO dto) {
        SessionLoginResultBO resultBO = sessionService.verifyMfaLogin(
                dto.getChallengeToken(),
                dto.getMethod(),
                dto.getCode()
        );
        LoginVO loginVO = new LoginVO();
        BeanUtils.copyProperties(resultBO, loginVO);
        return loginVO;
    }

    @Operation(summary = "发送邮箱验证码", security = {})
    @PostMapping("/email/code")
    @UserSession(OrganizationDeclaration.NONE)
    @ResponseMessage("验证码发送请求已提交，请注意查收邮箱")
    public void sendCode(@RequestBody @Valid EmailCodeDTO emailCodeDTO) {
        otpServiceFactory.get(OTPType.EmailVerify).generate(
                OTPGenerateContextBO.builder()
                        .creatorId(0L)
                        .receiver(emailCodeDTO.getEmail())
                        .businessType(emailCodeDTO.getBusinessType())
                        .build()
        );
    }

    @Operation(summary = "刷新会话", description = "用刷新凭证换发访问凭证。不改变当前组织。", security = {})
    @PostMapping("/refresh")
    @UserSession(OrganizationDeclaration.NONE)
    @ResponseMessage("刷新成功")
    public SessionRefreshVO refresh(@RequestBody @Valid RefreshSessionDTO refreshSessionDTO) {
        SessionRefreshResultBO resultBO = sessionService.refresh(refreshSessionDTO.getRefreshToken());
        SessionRefreshVO sessionRefreshVO = new SessionRefreshVO();
        BeanUtils.copyProperties(resultBO, sessionRefreshVO);
        return sessionRefreshVO;
    }

    @Operation(summary = "退出登录")
    @DeleteMapping("/")
    @UserSession(OrganizationDeclaration.NONE)
    @ResponseMessage("登出成功")
    public void logout(HttpServletRequest request) {
        String authHeader = request.getHeader("Authorization");
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return; // skipcq: TCV-001 没有凭证时安全链已经拒绝，进不到这里
        }
        String token = authHeader.substring(7);
        sessionService.logout(
                SessionLogoutParamsBO.builder()
                        .userId(currentUserContext.requireUserId())
                        .token(token)
                        .build()
        );
    }
}
