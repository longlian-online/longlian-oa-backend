package online.longlian.app.service.auth.mfa;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.enumeration.MfaAuditAction;
import online.longlian.app.common.enumeration.MfaFactorType;
import online.longlian.app.common.enumeration.MfaSubjectType;
import online.longlian.app.common.enumeration.MfaVerifyMethod;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.properties.MfaProperties;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.infra.mfa.MfaSecretEncryptor;
import online.longlian.app.infra.mfa.RecoveryCodeGenerator;
import online.longlian.app.infra.mfa.TotpVerifier;
import online.longlian.app.mapper.MfaAuditLogMapper;
import online.longlian.app.mapper.MfaCredentialMapper;
import online.longlian.app.mapper.MfaRecoveryCodeMapper;
import online.longlian.app.pojo.bo.auth.MfaChallengeBO;
import online.longlian.app.pojo.bo.auth.MfaChallengeVerifiedBO;
import online.longlian.app.pojo.bo.auth.MfaStatusResultBO;
import online.longlian.app.pojo.bo.auth.MfaTotpInitResultBO;
import online.longlian.app.pojo.entity.MfaAuditLog;
import online.longlian.app.pojo.entity.MfaCredential;
import online.longlian.app.pojo.entity.MfaRecoveryCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;

/**
 * 两步验证（2FA / MFA）核心领域服务，统一支撑用户端与系统管理端。
 */
@Service
@RequiredArgsConstructor
public class MfaService {

    private final MfaCredentialMapper credentialMapper;
    private final MfaRecoveryCodeMapper recoveryCodeMapper;
    private final MfaAuditLogMapper auditLogMapper;
    private final MfaChallengeStore challengeStore;
    private final MfaSecretEncryptor secretEncryptor;
    private final TotpVerifier totpVerifier;
    private final RecoveryCodeGenerator recoveryCodeGenerator;
    private final MfaProperties properties;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    @Value("${longlian.display-name:白箱}")
    private String displayName;

    public boolean isEnabled(MfaSubjectType subjectType, Long subjectId) {
        return !credentialMapper.findBySubject(subjectType, subjectId).isEmpty();
    }

    public Set<Long> findEnabledSubjectIds(MfaSubjectType subjectType, Collection<Long> subjectIds) {
        return credentialMapper.findEnabledSubjectIds(subjectType, subjectIds);
    }

    public MfaStatusResultBO getStatus(MfaSubjectType subjectType, Long subjectId) {
        List<MfaCredential> credentials = credentialMapper.findBySubject(subjectType, subjectId);
        if (credentials.isEmpty()) {
            return MfaStatusResultBO.builder()
                    .enabled(false)
                    .enabledAt(null)
                    .methods(List.of())
                    .remainingRecoveryCodes(0)
                    .build();
        }
        List<String> methods = credentials.stream()
                .map(MfaCredential::getFactorType)
                .distinct()
                .toList();
        LocalDateTime enabledAt = credentials.get(0).getCreatedAt();
        int remaining = recoveryCodeMapper.countUnusedBySubject(subjectType, subjectId);
        return MfaStatusResultBO.builder()
                .enabled(true)
                .enabledAt(enabledAt)
                .methods(methods)
                .remainingRecoveryCodes(remaining)
                .build();
    }

    public MfaChallengeBO createLoginChallenge(MfaSubjectType subjectType, Long subjectId) {
        List<MfaCredential> credentials = credentialMapper.findBySubject(subjectType, subjectId);
        if (credentials.isEmpty()) {
            return null;
        }
        List<String> methods = new ArrayList<>();
        for (MfaCredential credential : credentials) {
            if (!methods.contains(credential.getFactorType())) {
                methods.add(credential.getFactorType());
            }
        }
        if (recoveryCodeMapper.countUnusedBySubject(subjectType, subjectId) > 0) {
            methods.add(MfaVerifyMethod.RECOVERY_CODE.name());
        }
        String token = challengeStore.createChallenge(subjectType, subjectId, methods);
        return MfaChallengeBO.builder()
                .challengeToken(token)
                .methods(methods)
                .build();
    }

    @Transactional(rollbackFor = Exception.class)
    public MfaChallengeVerifiedBO verifyLoginChallenge(
            MfaSubjectType expectedSubjectType,
            String challengeToken,
            MfaVerifyMethod method,
            String code) {
        MfaChallengeStore.ChallengeState state = challengeStore.getChallenge(challengeToken);
        if (state == null || !expectedSubjectType.name().equals(state.getSubjectType())) {
            throw new AppException(ResultCode.UNAUTHORIZED, "验证会话已过期，请重新登录");
        }
        Long subjectId = state.getSubjectId();
        challengeStore.assertNotRateLimited(expectedSubjectType, subjectId);

        boolean verified;
        boolean usedRecovery = false;
        Integer remainingRecoveryCodes = null;
        if (method == MfaVerifyMethod.TOTP) {
            verified = verifyTotpCode(expectedSubjectType, subjectId, code);
        } else if (method == MfaVerifyMethod.RECOVERY_CODE) {
            verified = consumeRecoveryCode(expectedSubjectType, subjectId, code);
            if (verified) {
                usedRecovery = true;
                remainingRecoveryCodes = recoveryCodeMapper.countUnusedBySubject(expectedSubjectType, subjectId);
                recordAudit(expectedSubjectType, subjectId, MfaAuditAction.USE_RECOVERY, expectedSubjectType, subjectId, "");
            }
        } else {
            throw new AppException(ResultCode.PARAM_ERROR, "不支持的验证方式");
        }

        if (!verified) {
            challengeStore.recordSubjectFailure(expectedSubjectType, subjectId);
            challengeStore.recordChallengeFailure(challengeToken, state);
            throw new AppException(ResultCode.OPERATION_FAIL,
                    method == MfaVerifyMethod.RECOVERY_CODE ? "恢复码无效或已使用" : "动态验证码错误或已失效");
        }

        challengeStore.deleteChallenge(challengeToken);
        challengeStore.clearSubjectFailures(expectedSubjectType, subjectId);
        return MfaChallengeVerifiedBO.builder()
                .subjectType(expectedSubjectType)
                .subjectId(subjectId)
                .usedRecoveryCode(usedRecovery)
                .remainingRecoveryCodes(remainingRecoveryCodes)
                .build();
    }

    public MfaTotpInitResultBO initTotpSetup(MfaSubjectType subjectType, Long subjectId, String accountName) {
        if (credentialMapper.findTotpBySubject(subjectType, subjectId) != null) {
            throw new AppException(ResultCode.OPERATION_FAIL, "两步验证已开启，无需重复绑定");
        }
        String plainSecret = totpVerifier.generateSecret();
        String ciphertext = secretEncryptor.encrypt(plainSecret);
        String setupToken = challengeStore.savePendingTotpSetup(subjectType, subjectId, ciphertext);
        String otpauthUri = totpVerifier.buildOtpAuthUri(displayName, accountName, plainSecret);
        return MfaTotpInitResultBO.builder()
                .setupToken(setupToken)
                .otpauthUri(otpauthUri)
                .manualSecret(plainSecret)
                .build();
    }

    @Transactional(rollbackFor = Exception.class)
    public List<String> confirmTotpSetup(MfaSubjectType subjectType, Long subjectId, String setupToken, String code) {
        if (credentialMapper.findTotpBySubject(subjectType, subjectId) != null) {
            throw new AppException(ResultCode.OPERATION_FAIL, "两步验证已开启");
        }
        MfaChallengeStore.SetupState setup = challengeStore.getPendingTotpSetup(subjectType, subjectId);
        if (setup == null || !setup.getSetupToken().equals(setupToken)) {
            throw new AppException(ResultCode.OPERATION_FAIL, "绑定会话已过期，请重新初始化");
        }
        String plainSecret = secretEncryptor.decrypt(setup.getSecretCiphertext());
        OptionalLong matchedStep = totpVerifier.verify(plainSecret, code, clock.instant().getEpochSecond());
        if (matchedStep.isEmpty()) {
            throw new AppException(ResultCode.OPERATION_FAIL, "动态验证码错误，请检查验证器时间后重试");
        }
        if (!challengeStore.markTotpStepUsed(subjectType, subjectId, matchedStep.getAsLong())) {
            throw new AppException(ResultCode.OPERATION_FAIL, "该动态验证码已使用，请等待下一次刷新后重试");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        MfaCredential credential = MfaCredential.builder()
                .subjectType(subjectType.name())
                .subjectId(subjectId)
                .factorType(MfaFactorType.TOTP.name())
                .label("TOTP")
                .secretCiphertext(setup.getSecretCiphertext())
                .credentialKey(MfaCredentialMapper.TOTP_CREDENTIAL_KEY)
                .signCount(0L)
                .lastUsedAt(now)
                .createdAt(now)
                .updatedAt(now)
                .build();
        credentialMapper.insert(credential);

        List<String> recoveryCodes = replaceRecoveryCodes(subjectType, subjectId, now);
        recordAudit(subjectType, subjectId, MfaAuditAction.ENABLE_TOTP, subjectType, subjectId, "");
        challengeStore.deletePendingTotpSetup(subjectType, subjectId);
        return recoveryCodes;
    }

    @Transactional(rollbackFor = Exception.class)
    public List<String> regenerateRecoveryCodes(MfaSubjectType subjectType, Long subjectId, String totpCode) {
        if (credentialMapper.findTotpBySubject(subjectType, subjectId) == null) {
            throw new AppException(ResultCode.OPERATION_FAIL, "尚未开启两步验证");
        }
        challengeStore.assertNotRateLimited(subjectType, subjectId);
        if (!verifyTotpCode(subjectType, subjectId, totpCode)) {
            challengeStore.recordSubjectFailure(subjectType, subjectId);
            throw new AppException(ResultCode.OPERATION_FAIL, "动态验证码错误或已失效");
        }
        challengeStore.clearSubjectFailures(subjectType, subjectId);
        LocalDateTime now = LocalDateTime.now(clock);
        List<String> codes = replaceRecoveryCodes(subjectType, subjectId, now);
        recordAudit(subjectType, subjectId, MfaAuditAction.REGENERATE_RECOVERY, subjectType, subjectId, "");
        return codes;
    }

    @Transactional(rollbackFor = Exception.class)
    public void disableMfa(MfaSubjectType subjectType, Long subjectId, MfaVerifyMethod method, String code) {
        if (!isEnabled(subjectType, subjectId)) {
            throw new AppException(ResultCode.OPERATION_FAIL, "尚未开启两步验证");
        }
        challengeStore.assertNotRateLimited(subjectType, subjectId);
        boolean verified;
        if (method == MfaVerifyMethod.TOTP) {
            verified = verifyTotpCode(subjectType, subjectId, code);
        } else if (method == MfaVerifyMethod.RECOVERY_CODE) {
            verified = consumeRecoveryCode(subjectType, subjectId, code);
        } else {
            throw new AppException(ResultCode.PARAM_ERROR, "不支持的验证方式");
        }
        if (!verified) {
            challengeStore.recordSubjectFailure(subjectType, subjectId);
            throw new AppException(ResultCode.OPERATION_FAIL,
                    method == MfaVerifyMethod.RECOVERY_CODE ? "恢复码无效或已使用" : "动态验证码错误或已失效");
        }
        challengeStore.clearSubjectFailures(subjectType, subjectId);
        credentialMapper.deleteBySubject(subjectType, subjectId);
        recoveryCodeMapper.deleteBySubject(subjectType, subjectId);
        challengeStore.deletePendingTotpSetup(subjectType, subjectId);
        recordAudit(subjectType, subjectId, MfaAuditAction.DISABLE_2FA, subjectType, subjectId, "");
    }

    @Transactional(rollbackFor = Exception.class)
    public void resetByAdmin(
            MfaSubjectType targetSubjectType,
            Long targetSubjectId,
            Long operatorAdminId,
            String reason,
            String notifyEmail,
            String notifyUsername) {
        if (!isEnabled(targetSubjectType, targetSubjectId)) {
            throw new AppException(ResultCode.OPERATION_FAIL, "目标账号未开启两步验证");
        }
        String trimmedReason = reason == null ? "" : reason.trim();
        credentialMapper.deleteBySubject(targetSubjectType, targetSubjectId);
        recoveryCodeMapper.deleteBySubject(targetSubjectType, targetSubjectId);
        challengeStore.deletePendingTotpSetup(targetSubjectType, targetSubjectId);
        challengeStore.clearSubjectFailures(targetSubjectType, targetSubjectId);
        recordAudit(targetSubjectType, targetSubjectId, MfaAuditAction.ADMIN_RESET,
                MfaSubjectType.ADMIN, operatorAdminId, trimmedReason);
        if (targetSubjectType == MfaSubjectType.USER && StringUtils.hasText(notifyEmail)) {
            eventPublisher.publishEvent(new MfaResetNotificationEvent(notifyEmail, notifyUsername, trimmedReason));
        }
    }

    private boolean verifyTotpCode(MfaSubjectType subjectType, Long subjectId, String code) {
        MfaCredential credential = credentialMapper.findTotpBySubject(subjectType, subjectId);
        if (credential == null) {
            return false;
        }
        String plainSecret = secretEncryptor.decrypt(credential.getSecretCiphertext());
        OptionalLong matchedStep = totpVerifier.verify(plainSecret, code, clock.instant().getEpochSecond());
        if (matchedStep.isEmpty()) {
            return false;
        }
        if (!challengeStore.markTotpStepUsed(subjectType, subjectId, matchedStep.getAsLong())) {
            return false;
        }
        credentialMapper.markLastUsed(credential.getId(), LocalDateTime.now(clock));
        return true;
    }

    private boolean consumeRecoveryCode(MfaSubjectType subjectType, Long subjectId, String plainCode) {
        List<MfaRecoveryCode> unused = recoveryCodeMapper.findUnusedBySubject(subjectType, subjectId);
        LocalDateTime now = LocalDateTime.now(clock);
        for (MfaRecoveryCode candidate : unused) {
            if (recoveryCodeGenerator.matches(plainCode, candidate.getCodeHash())) {
                return recoveryCodeMapper.markUsedAtomically(candidate.getId(), now) == 1;
            }
        }
        return false;
    }

    private List<String> replaceRecoveryCodes(MfaSubjectType subjectType, Long subjectId, LocalDateTime now) {
        recoveryCodeMapper.deleteBySubject(subjectType, subjectId);
        List<String> plainCodes = recoveryCodeGenerator.generateCodes(properties.getRecoveryCodeCount());
        for (String plainCode : plainCodes) {
            MfaRecoveryCode entity = MfaRecoveryCode.builder()
                    .subjectType(subjectType.name())
                    .subjectId(subjectId)
                    .codeHash(recoveryCodeGenerator.hash(plainCode))
                    .createdAt(now)
                    .build();
            recoveryCodeMapper.insert(entity);
        }
        return plainCodes;
    }

    private void recordAudit(
            MfaSubjectType subjectType,
            Long subjectId,
            MfaAuditAction action,
            MfaSubjectType operatorType,
            Long operatorId,
            String reason) {
        auditLogMapper.insert(MfaAuditLog.builder()
                .subjectType(subjectType.name())
                .subjectId(subjectId)
                .action(action.name())
                .operatorType(operatorType.name())
                .operatorId(operatorId)
                .reason(reason == null ? "" : reason)
                .createdAt(LocalDateTime.now(clock))
                .build());
    }
}
