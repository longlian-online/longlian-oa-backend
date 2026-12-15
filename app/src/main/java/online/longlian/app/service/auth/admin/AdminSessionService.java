package online.longlian.app.service.auth.admin;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import online.longlian.app.common.enumeration.MfaSubjectType;
import online.longlian.app.common.enumeration.MfaVerifyMethod;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.util.JwtUtil;
import online.longlian.app.mapper.AdminMapper;
import online.longlian.app.pojo.bo.admin.AdminLoginParamsBO;
import online.longlian.app.pojo.bo.admin.AdminLoginResultBO;
import online.longlian.app.pojo.bo.admin.AdminLogoutParamsBO;
import online.longlian.app.pojo.bo.auth.MfaChallengeBO;
import online.longlian.app.pojo.bo.auth.MfaChallengeVerifiedBO;
import online.longlian.app.pojo.entity.Admin;
import online.longlian.app.service.auth.TokenBlacklistService;
import online.longlian.app.service.auth.mfa.MfaService;
import online.longlian.common.enumeration.TokenType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

@Service
@AllArgsConstructor
public class AdminSessionService {

    private final AdminMapper adminMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final TokenBlacklistService tokenBlacklistService;
    private final MfaService mfaService;
    private final Clock clock;

    @Transactional(rollbackFor = Exception.class)
    public AdminLoginResultBO login(@NonNull AdminLoginParamsBO params) {
        // 查询管理员
        Admin admin = adminMapper.selectOne(
                new LambdaQueryWrapper<Admin>()
                        .eq(Admin::getUsername, params.getUsername())
                        .last("LIMIT 1")
        );

        if (admin == null) {
            throw new AppException(ResultCode.USER_NOT_EXIT, "管理员不存在");
        }

        // 验证密码
        if (!passwordEncoder.matches(params.getPassword(), admin.getPassword())) {
            throw new AppException(ResultCode.PARAM_ERROR, "密码错误");
        }

        MfaChallengeBO challenge = mfaService.createLoginChallenge(MfaSubjectType.ADMIN, admin.getId());
        if (challenge != null) {
            return AdminLoginResultBO.builder()
                    .mfaRequired(Boolean.TRUE)
                    .mfaChallengeToken(challenge.getChallengeToken())
                    .mfaMethods(challenge.getMethods())
                    .build();
        }

        return completeLogin(admin, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public AdminLoginResultBO verifyMfaLogin(String challengeToken, MfaVerifyMethod method, String code) {
        MfaChallengeVerifiedBO verified = mfaService.verifyLoginChallenge(MfaSubjectType.ADMIN, challengeToken, method, code);
        Admin admin = adminMapper.selectById(verified.getSubjectId());
        if (admin == null) {
            throw new AppException(ResultCode.USER_NOT_EXIT, "管理员不存在");
        }
        return completeLogin(admin, verified.getRemainingRecoveryCodes());
    }

    public String reissueTokenAfterRevocation(Long adminId, String reason) {
        long cutoffMillis = clock.millis() - 1;
        tokenBlacklistService.blacklistUserTokensBefore(TokenType.Admin, adminId, cutoffMillis, reason);
        return jwtUtil.generateToken(adminId, TokenType.Admin.name().toLowerCase());
    }

    private AdminLoginResultBO completeLogin(Admin admin, Integer remainingRecoveryCodes) {
        LocalDateTime now = LocalDateTime.now(clock);

        adminMapper.update(
                null,
                new LambdaUpdateWrapper<Admin>()
                        .eq(Admin::getId, admin.getId())
                        .set(Admin::getLastLoginAt, now)
                        .set(Admin::getUpdatedAt, now)
        );

        String token = jwtUtil.generateToken(admin.getId(), TokenType.Admin.name().toLowerCase());

        return AdminLoginResultBO.builder()
                .adminId(admin.getId())
                .username(admin.getUsername())
                .role(admin.getRole())
                .token(token)
                .mfaRequired(Boolean.FALSE)
                .remainingRecoveryCodes(remainingRecoveryCodes)
                .build();
    }

    @Transactional(rollbackFor = Exception.class)
    public void logout(@NonNull AdminLogoutParamsBO params) {
        if (params.getToken() == null) {
            throw new AppException(ResultCode.UNAUTHORIZED);
        }
        long remainingSeconds = jwtUtil.getRemainingTimeSeconds(params.getToken());
        tokenBlacklistService.addToBlacklist(
                params.getToken(),
                TokenType.Admin,
                params.getAdminId(),
                "管理员主动注销",
                remainingSeconds
        );
    }

}
