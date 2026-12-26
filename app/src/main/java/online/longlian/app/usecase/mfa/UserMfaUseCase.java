package online.longlian.app.usecase.mfa;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.enumeration.MfaSubjectType;
import online.longlian.app.common.enumeration.MfaVerifyMethod;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.infra.otp.OTPServiceFactory;
import online.longlian.app.infra.otp.OTPStrategyService;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.bo.auth.MfaStatusResultBO;
import online.longlian.app.pojo.bo.auth.MfaTotpInitResultBO;
import online.longlian.app.pojo.bo.auth.SessionLoginResultBO;
import online.longlian.app.pojo.bo.common.OTPUseContextBO;
import online.longlian.app.pojo.bo.common.OTPValidateContextBO;
import online.longlian.app.pojo.entity.OneTimePassword;
import online.longlian.app.pojo.entity.User;
import online.longlian.app.service.auth.mfa.MfaService;
import online.longlian.app.service.auth.session.SessionService;
import online.longlian.common.enumeration.EmailVerifyBusinessType;
import online.longlian.common.enumeration.OTPType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 用户端个人两步验证编排用例。
 */
@Service
@RequiredArgsConstructor
public class UserMfaUseCase {

    private static final String VERIFY_TYPE_PASSWORD = "PASSWORD";
    private static final String VERIFY_TYPE_EMAIL_CODE = "EMAIL_CODE";

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final OTPServiceFactory otpServiceFactory;
    private final MfaService mfaService;
    private final SessionService sessionService;

    public MfaStatusResultBO getStatus(Long userId) {
        return mfaService.getStatus(MfaSubjectType.USER, userId);
    }

    @Transactional(rollbackFor = Exception.class)
    public MfaTotpInitResultBO initTotpSetup(Long userId, String verifyType, String password, String emailCode) {
        User user = requireUser(userId);
        if (VERIFY_TYPE_PASSWORD.equalsIgnoreCase(verifyType)) {
            if (!StringUtils.hasText(password) || !passwordEncoder.matches(password, user.getPassword())) {
                throw new AppException(ResultCode.OPERATION_FAIL, "当前密码错误");
            }
        } else if (VERIFY_TYPE_EMAIL_CODE.equalsIgnoreCase(verifyType)) {
            if (!StringUtils.hasText(user.getEmail())) {
                throw new AppException(ResultCode.OPERATION_FAIL, "尚未绑定邮箱，请使用密码核验");
            }
            if (!StringUtils.hasText(emailCode)) {
                throw new AppException(ResultCode.PARAM_ERROR, "邮箱验证码不能为空");
            }
            OTPStrategyService emailVerifyService = otpServiceFactory.get(OTPType.EmailVerify);
            OneTimePassword otp = emailVerifyService.getValid(OTPValidateContextBO.builder()
                    .code(emailCode)
                    .target(user.getEmail())
                    .businessType(EmailVerifyBusinessType.MFA_SETUP)
                    .build());
            emailVerifyService.use(OTPUseContextBO.builder().otpId(otp.getId()).build());
        } else {
            throw new AppException(ResultCode.PARAM_ERROR, "不支持的身份核验方式");
        }
        return mfaService.initTotpSetup(MfaSubjectType.USER, userId, user.getUsername());
    }

    public List<String> confirmTotpSetup(Long userId, String setupToken, String code) {
        requireUser(userId);
        return mfaService.confirmTotpSetup(MfaSubjectType.USER, userId, setupToken, code);
    }

    public List<String> regenerateRecoveryCodes(Long userId, String totpCode) {
        requireUser(userId);
        return mfaService.regenerateRecoveryCodes(MfaSubjectType.USER, userId, totpCode);
    }

    @Transactional(rollbackFor = Exception.class)
    public SessionLoginResultBO disableMfa(Long userId, String password, MfaVerifyMethod method, String code) {
        User user = requireUser(userId);
        if (!passwordEncoder.matches(password, user.getPassword())) {
            throw new AppException(ResultCode.OPERATION_FAIL, "当前密码错误");
        }
        mfaService.disableMfa(MfaSubjectType.USER, userId, method, code);
        return sessionService.reissueSessionAfterRevocation(userId, "用户关闭两步验证");
    }

    private User requireUser(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new AppException(ResultCode.USER_NOT_EXIT, "用户不存在");
        }
        return user;
    }
}
