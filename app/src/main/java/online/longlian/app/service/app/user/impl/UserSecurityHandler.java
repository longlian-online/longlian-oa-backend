package online.longlian.app.service.app.user.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.bo.app.user.UserBindEmailParamsBO;
import online.longlian.app.pojo.bo.app.user.UserChangePasswordParamsBO;
import online.longlian.app.pojo.bo.app.user.UserResetPasswordParamsBO;
import online.longlian.app.pojo.bo.common.OTPUseContextBO;
import online.longlian.app.pojo.bo.common.OTPValidateContextBO;
import online.longlian.app.pojo.entity.OneTimePassword;
import online.longlian.app.pojo.entity.User;
import online.longlian.app.service.app.session.SessionService;
import online.longlian.app.service.auth.TokenBlacklistService;
import online.longlian.app.service.open.OpenApiKeyService;
import online.longlian.app.service.otp.OTPServiceFactory;
import online.longlian.app.service.otp.OTPStrategyService;
import online.longlian.common.enumeration.EmailVerifyBusinessType;
import online.longlian.common.enumeration.OTPType;
import online.longlian.common.enumeration.TokenType;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

/**
 * 用户密码、邮箱绑定与全设备会话/OpenAPI 密钥失效处理。
 */
@Component
@RequiredArgsConstructor
public class UserSecurityHandler {

    private final PasswordEncoder passwordEncoder;
    private final UserMapper userMapper;
    private final OTPServiceFactory otpServiceFactory;
    private final SessionService sessionService;
    private final TokenBlacklistService tokenBlacklistService;
    private final OpenApiKeyService openApiKeyService;

    @Transactional(rollbackFor = Exception.class)
    void resetPassword(UserResetPasswordParamsBO params) {
        OTPStrategyService emailVerifyService = otpServiceFactory.get(OTPType.EmailVerify);
        OneTimePassword emailOtp = emailVerifyService.getValid(
                OTPValidateContextBO.builder()
                        .code(params.getCode())
                        .target(params.getEmail())
                        .businessType(EmailVerifyBusinessType.FORGOT_PASSWORD)
                        .build()
        );
        User user = userMapper.selectOne(
                new LambdaQueryWrapper<User>()
                        .eq(User::getEmail, params.getEmail())
                        .last("LIMIT 1")
        );
        if (user == null) {
            throw new AppException(ResultCode.USER_NOT_EXIT);
        }

        replacePassword(user, passwordEncoder.encode(params.getPassword()));
        clearSessionAfterCommit(user.getId());
        emailVerifyService.use(OTPUseContextBO.builder().otpId(emailOtp.getId()).build());
    }

    @Transactional(rollbackFor = Exception.class)
    void changePassword(UserChangePasswordParamsBO params) {
        User user = userMapper.selectById(params.getUserId());
        if (user == null) {
            throw new AppException(ResultCode.USER_NOT_EXIT);
        }
        if (!passwordEncoder.matches(params.getOldPassword(), user.getPassword())) {
            throw new AppException(ResultCode.OPERATION_FAIL, "原密码错误");
        }

        replacePassword(user, passwordEncoder.encode(params.getNewPassword()));
        clearSessionAfterCommit(user.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    void bindEmail(UserBindEmailParamsBO params) {
        User user = userMapper.selectById(params.getUserId());
        if (user == null) {
            throw new AppException(ResultCode.USER_NOT_EXIT);
        }
        if (StringUtils.hasText(user.getEmail())) {
            throw new AppException(ResultCode.OPERATION_FAIL, "邮箱已绑定");
        }

        OTPStrategyService emailVerifyService = otpServiceFactory.get(OTPType.EmailVerify);
        OneTimePassword emailOtp = emailVerifyService.getValid(
                OTPValidateContextBO.builder()
                        .code(params.getCode())
                        .target(params.getEmail())
                        .businessType(EmailVerifyBusinessType.BIND_EMAIL)
                        .build()
        );
        try {
            int updated = userMapper.update(null, new LambdaUpdateWrapper<User>()
                    .set(User::getEmail, params.getEmail())
                    .eq(User::getId, user.getId())
                    .and(wrapper -> wrapper.isNull(User::getEmail).or().eq(User::getEmail, "")));
            if (updated == 0) {
                throw new AppException(ResultCode.OPERATION_FAIL, "邮箱已绑定");
            }
        } catch (DuplicateKeyException exception) {
            throw new AppException(ResultCode.OPERATION_FAIL, "邮箱已存在");
        }
        emailVerifyService.use(OTPUseContextBO.builder().otpId(emailOtp.getId()).build());
        clearSessionAfterCommit(user.getId());
    }

    private void clearSessionAfterCommit(Long userId) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                sessionService.clearUserSessionCache(userId);
            }
        });
    }

    private void replacePassword(User user, String encodedPassword) {
        user.setPassword(encodedPassword);
        userMapper.update(null, new LambdaUpdateWrapper<User>()
                .eq(User::getId, user.getId())
                .set(User::getPassword, encodedPassword));
        // 先作废刷新会话，再写入访问凭证截点。截点取在刷新锁释放之后，并发换发的新访问凭证也会落在截点之前。
        sessionService.revokeRefreshSessions(user.getId());
        tokenBlacklistService.blacklistAllUserTokens(TokenType.User, user.getId(), "密码变更");
        // 密码变更后 OpenAPI 密钥的凭证基础等同失效，全部吊销，需要时由用户重建
        openApiKeyService.revokeAllForUser(user.getId());
    }
}
