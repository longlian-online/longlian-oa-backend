package online.longlian.app.service.auth.mfa;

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
import online.longlian.app.pojo.entity.MfaCredential;
import online.longlian.app.pojo.entity.MfaRecoveryCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MfaServiceTest {

    @Mock private MfaCredentialMapper credentialMapper;
    @Mock private MfaRecoveryCodeMapper recoveryCodeMapper;
    @Mock private MfaAuditLogMapper auditLogMapper;
    @Mock private MfaChallengeStore challengeStore;
    @Mock private ApplicationEventPublisher eventPublisher;

    private MfaProperties properties;
    private MfaSecretEncryptor encryptor;
    private TotpVerifier totpVerifier;
    private RecoveryCodeGenerator recoveryCodeGenerator;
    private Clock fixedClock;
    private MfaService mfaService;

    @BeforeEach
    void setUp() {
        properties = new MfaProperties();
        properties.setSecretKey("unit-test-mfa-secret-key-123456");
        encryptor = new MfaSecretEncryptor(properties);
        totpVerifier = new TotpVerifier();
        recoveryCodeGenerator = new RecoveryCodeGenerator();
        fixedClock = Clock.fixed(Instant.ofEpochSecond(1_700_000_010L), ZoneOffset.UTC);
        mfaService = new MfaService(
                credentialMapper,
                recoveryCodeMapper,
                auditLogMapper,
                challengeStore,
                encryptor,
                totpVerifier,
                recoveryCodeGenerator,
                properties,
                eventPublisher,
                fixedClock
        );
        ReflectionTestUtils.setField(mfaService, "displayName", "白箱");
    }

    @Test
    void shouldReturnDisabledAndEnabledStatus() {
        when(credentialMapper.findBySubject(MfaSubjectType.USER, 1L)).thenReturn(List.of());
        MfaStatusResultBO disabled = mfaService.getStatus(MfaSubjectType.USER, 1L);
        assertThat(disabled.isEnabled()).isFalse();
        assertThat(disabled.getMethods()).isEmpty();
        assertThat(disabled.getRemainingRecoveryCodes()).isZero();

        LocalDateTime createdAt = LocalDateTime.of(2026, 12, 8, 10, 0);
        when(credentialMapper.findBySubject(MfaSubjectType.USER, 2L)).thenReturn(List.of(
                MfaCredential.builder().factorType(MfaFactorType.TOTP.name()).createdAt(createdAt).build()
        ));
        when(recoveryCodeMapper.countUnusedBySubject(MfaSubjectType.USER, 2L)).thenReturn(6);

        MfaStatusResultBO enabled = mfaService.getStatus(MfaSubjectType.USER, 2L);
        assertThat(enabled.isEnabled()).isTrue();
        assertThat(enabled.getEnabledAt()).isEqualTo(createdAt);
        assertThat(enabled.getMethods()).containsExactly("TOTP");
        assertThat(enabled.getRemainingRecoveryCodes()).isEqualTo(6);
    }

    @Test
    void shouldInitAndConfirmTotpSetup() {
        when(credentialMapper.findTotpBySubject(MfaSubjectType.USER, 10L)).thenReturn(null);
        when(challengeStore.savePendingTotpSetup(eq(MfaSubjectType.USER), eq(10L), anyString()))
                .thenReturn("setup-tok");

        MfaTotpInitResultBO init = mfaService.initTotpSetup(MfaSubjectType.USER, 10L, "alice");
        assertThat(init.getSetupToken()).isEqualTo("setup-tok");
        assertThat(init.getManualSecret()).hasSize(32);
        assertThat(init.getOtpauthUri()).contains("secret=" + init.getManualSecret());

        String encrypted = encryptor.encrypt(init.getManualSecret());
        when(challengeStore.getPendingTotpSetup(MfaSubjectType.USER, 10L))
                .thenReturn(MfaChallengeStore.SetupState.builder()
                        .setupToken("setup-tok")
                        .secretCiphertext(encrypted)
                        .build());
        String code = totpVerifier.generateCode(init.getManualSecret(), fixedClock.instant().getEpochSecond());
        when(challengeStore.markTotpStepUsed(eq(MfaSubjectType.USER), eq(10L), anyLong())).thenReturn(true);

        List<String> recoveryCodes = mfaService.confirmTotpSetup(MfaSubjectType.USER, 10L, "setup-tok", code);
        assertThat(recoveryCodes).hasSize(8);
        verify(credentialMapper).insert(any(MfaCredential.class));
        verify(recoveryCodeMapper, times(8)).insert(any(MfaRecoveryCode.class));
        verify(challengeStore).deletePendingTotpSetup(MfaSubjectType.USER, 10L);
    }

    @Test
    void shouldRejectReplayedTotpAndWrongSubjectChallenge() {
        when(challengeStore.getChallenge("tok-admin")).thenReturn(
                MfaChallengeStore.ChallengeState.builder()
                        .subjectType(MfaSubjectType.ADMIN.name())
                        .subjectId(1L)
                        .failCount(0)
                        .build()
        );
        assertThatThrownBy(() -> mfaService.verifyLoginChallenge(MfaSubjectType.USER, "tok-admin", MfaVerifyMethod.TOTP, "123456"))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.UNAUTHORIZED.getCode());

        String secret = totpVerifier.generateSecret();
        String code = totpVerifier.generateCode(secret, fixedClock.instant().getEpochSecond());
        when(challengeStore.getChallenge("tok-user")).thenReturn(
                MfaChallengeStore.ChallengeState.builder()
                        .subjectType(MfaSubjectType.USER.name())
                        .subjectId(5L)
                        .failCount(0)
                        .build()
        );
        when(credentialMapper.findTotpBySubject(MfaSubjectType.USER, 5L)).thenReturn(
                MfaCredential.builder().id(99L).secretCiphertext(encryptor.encrypt(secret)).build()
        );
        when(challengeStore.markTotpStepUsed(eq(MfaSubjectType.USER), eq(5L), anyLong())).thenReturn(false);

        assertThatThrownBy(() -> mfaService.verifyLoginChallenge(MfaSubjectType.USER, "tok-user", MfaVerifyMethod.TOTP, code))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.OPERATION_FAIL.getCode());
        verify(challengeStore).recordSubjectFailure(MfaSubjectType.USER, 5L);
        verify(challengeStore).recordChallengeFailure(eq("tok-user"), any());
    }

    @Test
    void shouldVerifyRecoveryCodeAndPublishAuditOnAdminReset() {
        String plainRecovery = recoveryCodeGenerator.generateCodes(1).get(0);
        String hashed = recoveryCodeGenerator.hash(plainRecovery);
        MfaChallengeStore.ChallengeState state = MfaChallengeStore.ChallengeState.builder()
                .subjectType(MfaSubjectType.ADMIN.name())
                .subjectId(2L)
                .failCount(0)
                .build();
        when(challengeStore.getChallenge("adm-tok")).thenReturn(state);
        when(recoveryCodeMapper.findUnusedBySubject(MfaSubjectType.ADMIN, 2L)).thenReturn(List.of(
                MfaRecoveryCode.builder().id(50L).codeHash(hashed).build()
        ));
        when(recoveryCodeMapper.markUsedAtomically(eq(50L), any())).thenReturn(1);
        when(recoveryCodeMapper.countUnusedBySubject(MfaSubjectType.ADMIN, 2L)).thenReturn(7);

        MfaChallengeVerifiedBO verified = mfaService.verifyLoginChallenge(
                MfaSubjectType.ADMIN, "adm-tok", MfaVerifyMethod.RECOVERY_CODE, plainRecovery.toLowerCase());
        assertThat(verified.isUsedRecoveryCode()).isTrue();
        assertThat(verified.getRemainingRecoveryCodes()).isEqualTo(7);
        verify(challengeStore).deleteChallenge("adm-tok");

        when(credentialMapper.findBySubject(MfaSubjectType.USER, 8L)).thenReturn(List.of(
                MfaCredential.builder().id(1L).factorType("TOTP").build()
        ));
        mfaService.resetByAdmin(MfaSubjectType.USER, 8L, 1L, "手机丢失", "u@example.com", "bob");
        verify(credentialMapper).deleteBySubject(MfaSubjectType.USER, 8L);
        verify(recoveryCodeMapper).deleteBySubject(MfaSubjectType.USER, 8L);
        verify(eventPublisher).publishEvent(new MfaResetNotificationEvent("u@example.com", "bob", "手机丢失"));
    }

    @Test
    void shouldCreateLoginChallengeWithAvailableMethods() {
        when(credentialMapper.findBySubject(MfaSubjectType.USER, 3L)).thenReturn(List.of(
                MfaCredential.builder().factorType(MfaFactorType.TOTP.name()).build()
        ));
        when(recoveryCodeMapper.countUnusedBySubject(MfaSubjectType.USER, 3L)).thenReturn(3);
        when(challengeStore.createChallenge(eq(MfaSubjectType.USER), eq(3L), anyList())).thenReturn("ch-1");

        MfaChallengeBO challenge = mfaService.createLoginChallenge(MfaSubjectType.USER, 3L);
        assertThat(challenge).isNotNull();
        assertThat(challenge.getChallengeToken()).isEqualTo("ch-1");
        assertThat(challenge.getMethods()).containsExactly("TOTP", "RECOVERY_CODE");

        when(credentialMapper.findBySubject(MfaSubjectType.USER, 4L)).thenReturn(List.of());
        assertThat(mfaService.createLoginChallenge(MfaSubjectType.USER, 4L)).isNull();
    }

    @Test
    void shouldRegenerateDisableAndGuardErrorPaths() {
        // Regenerate when not enabled -> error
        when(credentialMapper.findTotpBySubject(MfaSubjectType.USER, 20L)).thenReturn(null);
        assertThatThrownBy(() -> mfaService.regenerateRecoveryCodes(MfaSubjectType.USER, 20L, "123456"))
                .isInstanceOf(AppException.class);

        // Regenerate success & wrong code
        String secret = totpVerifier.generateSecret();
        String code = totpVerifier.generateCode(secret, fixedClock.instant().getEpochSecond());
        when(credentialMapper.findTotpBySubject(MfaSubjectType.USER, 21L))
                .thenReturn(MfaCredential.builder().id(1L).secretCiphertext(encryptor.encrypt(secret)).build());
        when(challengeStore.markTotpStepUsed(eq(MfaSubjectType.USER), eq(21L), anyLong())).thenReturn(true);

        List<String> regenerated = mfaService.regenerateRecoveryCodes(MfaSubjectType.USER, 21L, code);
        assertThat(regenerated).hasSize(8);

        assertThatThrownBy(() -> mfaService.regenerateRecoveryCodes(MfaSubjectType.USER, 21L, "000000"))
                .isInstanceOf(AppException.class);

        // Disable when not enabled
        when(credentialMapper.findBySubject(MfaSubjectType.USER, 22L)).thenReturn(List.of());
        assertThatThrownBy(() -> mfaService.disableMfa(MfaSubjectType.USER, 22L, MfaVerifyMethod.TOTP, "123456"))
                .isInstanceOf(AppException.class);

        // Disable with TOTP success
        when(credentialMapper.findBySubject(MfaSubjectType.USER, 21L)).thenReturn(List.of(
                MfaCredential.builder().id(1L).factorType("TOTP").build()
        ));
        mfaService.disableMfa(MfaSubjectType.USER, 21L, MfaVerifyMethod.TOTP, code);
        verify(credentialMapper).deleteBySubject(MfaSubjectType.USER, 21L);

        // Disable with invalid recovery code
        when(recoveryCodeMapper.findUnusedBySubject(MfaSubjectType.USER, 21L)).thenReturn(List.of());
        assertThatThrownBy(() -> mfaService.disableMfa(MfaSubjectType.USER, 21L, MfaVerifyMethod.RECOVERY_CODE, "AAAA-BBBB"))
                .isInstanceOf(AppException.class);

        // Reset when not enabled
        assertThatThrownBy(() -> mfaService.resetByAdmin(MfaSubjectType.USER, 22L, 1L, "原因", null, "u"))
                .isInstanceOf(AppException.class);
    }

    @Test
    void shouldRejectUnsupportedMethodsSetupErrorsAndMissingTotpCredential() {
        // Unsupported method on verifyLoginChallenge
        when(challengeStore.getChallenge("tok-null-method")).thenReturn(
                MfaChallengeStore.ChallengeState.builder()
                        .subjectType(MfaSubjectType.USER.name())
                        .subjectId(30L)
                        .failCount(0)
                        .build()
        );
        assertThatThrownBy(() -> mfaService.verifyLoginChallenge(MfaSubjectType.USER, "tok-null-method", null, "123456"))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        // Missing TOTP credential during verifyLoginChallenge
        when(credentialMapper.findTotpBySubject(MfaSubjectType.USER, 30L)).thenReturn(null);
        assertThatThrownBy(() -> mfaService.verifyLoginChallenge(MfaSubjectType.USER, "tok-null-method", MfaVerifyMethod.TOTP, "123456"))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.OPERATION_FAIL.getCode());

        // Unsupported method on disableMfa
        when(credentialMapper.findBySubject(MfaSubjectType.USER, 30L)).thenReturn(List.of(
                MfaCredential.builder().id(1L).factorType("TOTP").build()
        ));
        assertThatThrownBy(() -> mfaService.disableMfa(MfaSubjectType.USER, 30L, null, "123456"))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        // initTotpSetup & confirmTotpSetup when already enabled
        when(credentialMapper.findTotpBySubject(MfaSubjectType.USER, 31L))
                .thenReturn(MfaCredential.builder().id(2L).factorType("TOTP").build());
        assertThatThrownBy(() -> mfaService.initTotpSetup(MfaSubjectType.USER, 31L, "alice"))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.OPERATION_FAIL.getCode());
        assertThatThrownBy(() -> mfaService.confirmTotpSetup(MfaSubjectType.USER, 31L, "tok", "123456"))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.OPERATION_FAIL.getCode());

        // confirmTotpSetup with expired / mismatched setup token
        when(credentialMapper.findTotpBySubject(MfaSubjectType.USER, 32L)).thenReturn(null);
        when(challengeStore.getPendingTotpSetup(MfaSubjectType.USER, 32L)).thenReturn(null);
        assertThatThrownBy(() -> mfaService.confirmTotpSetup(MfaSubjectType.USER, 32L, "tok", "123456"))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.OPERATION_FAIL.getCode());

        String secret = totpVerifier.generateSecret();
        String encrypted = encryptor.encrypt(secret);
        when(challengeStore.getPendingTotpSetup(MfaSubjectType.USER, 32L))
                .thenReturn(MfaChallengeStore.SetupState.builder()
                        .setupToken("expected-tok")
                        .secretCiphertext(encrypted)
                        .build());
        assertThatThrownBy(() -> mfaService.confirmTotpSetup(MfaSubjectType.USER, 32L, "wrong-tok", "123456"))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.OPERATION_FAIL.getCode());

        // confirmTotpSetup with invalid TOTP code
        assertThatThrownBy(() -> mfaService.confirmTotpSetup(MfaSubjectType.USER, 32L, "expected-tok", "000000"))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.OPERATION_FAIL.getCode());

        // confirmTotpSetup with replayed TOTP step
        String validCode = totpVerifier.generateCode(secret, fixedClock.instant().getEpochSecond());
        when(challengeStore.markTotpStepUsed(eq(MfaSubjectType.USER), eq(32L), anyLong())).thenReturn(false);
        assertThatThrownBy(() -> mfaService.confirmTotpSetup(MfaSubjectType.USER, 32L, "expected-tok", validCode))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.OPERATION_FAIL.getCode());
    }
}
