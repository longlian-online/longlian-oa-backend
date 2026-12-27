package online.longlian.app.service.user;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.GroupApplicationMapper;
import online.longlian.app.mapper.OrganizationJoinOtpMapper;
import online.longlian.app.mapper.OrganizationMapper;
import online.longlian.app.mapper.OrganizationMemberMapper;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.bo.user.UserGetMyInfoResultBO;
import online.longlian.app.pojo.bo.user.UserResetPasswordParamsBO;
import online.longlian.app.pojo.bo.user.UserChangePasswordParamsBO;
import online.longlian.app.pojo.bo.user.UserBindEmailParamsBO;
import online.longlian.app.pojo.bo.user.UserUpdateMyInfoParamsBO;
import online.longlian.app.pojo.bo.user.UserConfigParamsBO;
import online.longlian.app.pojo.bo.common.OTPUseContextBO;
import online.longlian.app.pojo.bo.common.OTPValidateContextBO;
import online.longlian.app.pojo.bo.common.ResourceReadUrlGetResultBO;
import online.longlian.app.pojo.entity.OneTimePassword;
import online.longlian.app.pojo.bo.common.ResourceBindParamsBO;
import online.longlian.app.pojo.entity.GroupApplication;
import online.longlian.app.pojo.entity.Organization;
import online.longlian.app.pojo.entity.OrganizationMember;
import online.longlian.app.pojo.entity.OrganizationJoinOtp;
import online.longlian.app.pojo.entity.User;
import online.longlian.app.pojo.bo.user.UserRegisterByInviteParamsBO;
import online.longlian.app.pojo.bo.user.UserSwitchOrgParamsBO;
import online.longlian.app.pojo.bo.user.UserSwitchOrgResultBO;
import online.longlian.app.service.auth.TokenBlacklistService;
import online.longlian.app.service.auth.session.SessionService;
import online.longlian.app.usecase.notification.AdminReviewNotificationPublisher;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.app.infra.otp.OTPServiceFactory;
import online.longlian.app.infra.otp.OTPStrategyService;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.common.enumeration.EmailVerifyBusinessType;
import online.longlian.common.enumeration.InboxNotificationKind;
import online.longlian.common.enumeration.OTPType;
import online.longlian.common.enumeration.Status;
import online.longlian.common.enumeration.TokenType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private OrganizationMapper organizationMapper;
    @Mock
    private OrganizationMemberMapper organizationMemberMapper;
    @Mock
    private OrganizationJoinOtpMapper organizationJoinOtpMapper;
    @Mock
    private GroupApplicationMapper groupApplicationMapper;
    @Mock
    private ResourceService resourceService;
    @Mock
    private UserMapper userMapper;
    @Mock
    private OrganizationMembershipService organizationMembershipService;
    @Mock
    private OTPServiceFactory otpServiceFactory;
    @Mock
    private OTPStrategyService emailVerifyService;
    @Mock
    private OTPStrategyService joinInviteService;
    @Mock
    private SessionService sessionService;
    @Mock
    private TokenBlacklistService tokenBlacklistService;
    @Mock
    private AdminReviewNotificationPublisher adminReviewNotificationPublisher;
    @Mock
    private online.longlian.app.service.auth.OpenApiKeyService openApiKeyService;

    private UserService service;

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), User.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), GroupApplication.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), Organization.class);
        online.longlian.app.service.rbac.OrgRbacService orgRbacService = mock(online.longlian.app.service.rbac.OrgRbacService.class);
        online.longlian.app.service.rbac.OrgRoleService orgRoleService = mock(online.longlian.app.service.rbac.OrgRoleService.class);
        lenient().when(orgRbacService.resolveEffectivePermissions(any(), any())).thenReturn(List.of());
        UserProfileHandler profileHandler = new UserProfileHandler(
                organizationMapper, organizationMemberMapper, resourceService, orgRbacService, userMapper,
                organizationMembershipService, online.longlian.app.common.config.JacksonConfig.createObjectMapper());
        UserSecurityHandler securityHandler = new UserSecurityHandler(
                passwordEncoder, userMapper, otpServiceFactory, sessionService, tokenBlacklistService, openApiKeyService);
        UserOnboardingHandler onboardingHandler = new UserOnboardingHandler(
                passwordEncoder, organizationMapper, organizationMemberMapper, organizationJoinOtpMapper,
                groupApplicationMapper, userMapper, otpServiceFactory,
                mock(online.longlian.app.infra.event.DomainEventBus.class),
                Clock.systemUTC(), adminReviewNotificationPublisher, orgRoleService);
        service = new UserService(profileHandler, securityHandler, onboardingHandler);
    }

    @ParameterizedTest
    @CsvSource(value = {
            "{}|true",
            "{\"emailNotificationsEnabled\":false}|false",
            "{\"emailNotificationsEnabled\":true}|true"
    }, delimiter = '|')
    void shouldResolveCurrentEmailNotificationPreference(String config, boolean enabled) {
        when(userMapper.selectById(1L)).thenReturn(User.builder().id(1L)
                .email("user@example.com").config(config).build());

        assertThat(service.getEmailNotificationRecipient(1L).isEmailNotificationsEnabled()).isEqualTo(enabled);
        assertThat(service.getEmailNotificationRecipient(1L).rejectsKind(online.longlian.common.enumeration.InboxNotificationKind.TASK_READY))
                .isFalse();
    }

    @Test
    void shouldReportKindRejectionSeparatelyFromTheEmailSwitch() {
        when(userMapper.selectById(1L)).thenReturn(User.builder().id(1L).email("user@example.com")
                .config("{\"notificationKinds\":{\"TASK_READY\":false}}").build());

        var recipient = service.getEmailNotificationRecipient(1L);

        assertThat(recipient.isEmailNotificationsEnabled()).isTrue();
        assertThat(recipient.rejectsKind(online.longlian.common.enumeration.InboxNotificationKind.TASK_READY)).isTrue();
        assertThat(recipient.rejectsKind(online.longlian.common.enumeration.InboxNotificationKind.ITEM_COMPLETED)).isFalse();
    }

    @Test
    void shouldResolveOrganizationNotificationPreferencesIndependently() {
        String config = """
                {
                  "emailNotificationsEnabled": true,
                  "notificationKinds": {
                    "TASK_READY": false,
                    "ITEM_COMPLETED": true
                  },
                  "organizationNotifications": {
                    "10": {
                      "emailNotificationsEnabled": false
                    },
                    "20": {
                      "notificationKinds": {
                        "TASK_READY": true,
                        "ITEM_COMPLETED": false
                      }
                    }
                  }
                }
                """;
        when(userMapper.selectById(1L)).thenReturn(User.builder().id(1L).email("user@example.com")
                .config(config).build());

        var recipient = service.getEmailNotificationRecipient(1L);

        assertThat(recipient.isEmailNotificationsEnabled()).isTrue();
        assertThat(recipient.rejectsKind(InboxNotificationKind.TASK_READY)).isTrue();
        assertThat(recipient.rejectsKind(InboxNotificationKind.ITEM_COMPLETED)).isFalse();

        assertThat(recipient.rejectsOrg(10L)).isTrue();
        assertThat(recipient.rejectsOrg(20L)).isFalse();
        assertThat(recipient.rejectsOrg(30L)).isFalse();
        assertThat(recipient.rejectsOrg(null)).isFalse();

        assertThat(recipient.rejectsOrgKind(20L, InboxNotificationKind.ITEM_COMPLETED)).isTrue();
        assertThat(recipient.rejectsOrgKind(20L, InboxNotificationKind.TASK_READY)).isFalse();
        assertThat(recipient.rejectsOrgKind(20L, InboxNotificationKind.TASK_ASSIGNED)).isFalse();
        assertThat(recipient.rejectsOrgKind(30L, InboxNotificationKind.ITEM_COMPLETED)).isFalse();
        assertThat(recipient.rejectsOrgKind(null, InboxNotificationKind.ITEM_COMPLETED)).isFalse();
    }

    @Test
    void shouldRejectConfigOperationsWhenUserNoLongerExists() {
        UserConfigParamsBO params = new UserConfigParamsBO(1L, Map.of("emailNotificationsEnabled", false));
        assertThatThrownBy(() -> service.replaceConfig(params))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.USER_NOT_EXIT.getCode());
        assertThatThrownBy(() -> service.patchConfig(params))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.USER_NOT_EXIT.getCode());
        assertThatThrownBy(() -> service.getConfig(1L))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.USER_NOT_EXIT.getCode());
    }

    @Test
    void shouldHandleBlankMalformedAndNullPatchConfigViaJackson() throws Exception {
        when(userMapper.selectById(1L)).thenReturn(User.builder().id(1L).email("u@example.com").config(" ").build());
        assertThat(service.getConfig(1L).getConfig()).isEmpty();
        assertThat(service.getEmailNotificationRecipient(1L).isEmailNotificationsEnabled()).isTrue();

        when(userMapper.selectById(3L)).thenReturn(User.builder().id(3L).email("u3@example.com")
                .config("{\"theme\":\"dark\"}").build());
        assertThat(service.getConfig(3L).getConfig()).containsEntry("theme", "dark");

        when(userMapper.selectById(4L)).thenReturn(User.builder().id(4L).email("u4@example.com")
                .config("null").build());
        assertThat(service.getConfig(4L).getConfig()).isEmpty();

        when(userMapper.selectById(2L)).thenReturn(User.builder().id(2L).email("u2@example.com").config("{broken").build());
        assertThat(service.getEmailNotificationRecipient(2L).isEmailNotificationsEnabled()).isTrue();
        assertThatThrownBy(() -> service.getConfig(2L)).isInstanceOf(IllegalStateException.class);

        when(userMapper.patchConfig(eq(1L), any())).thenReturn(1);
        java.util.Map<String, Object> patch = new java.util.LinkedHashMap<>();
        patch.put("theme", null);
        service.patchConfig(new UserConfigParamsBO(1L, patch));
        verify(userMapper).patchConfig(1L, "{\"theme\":null}");

        when(userMapper.replaceConfig(1L, "{\"theme\":\"light\"}")).thenReturn(1);
        service.replaceConfig(new UserConfigParamsBO(1L, Map.of("theme", "light")));
        verify(userMapper).replaceConfig(1L, "{\"theme\":\"light\"}");

        when(userMapper.selectById(99L)).thenReturn(null);
        assertThat(service.getEmailNotificationRecipient(99L)).isNull();

        com.fasterxml.jackson.databind.ObjectMapper failingMapper = mock(com.fasterxml.jackson.databind.ObjectMapper.class);
        when(failingMapper.writeValueAsString(any()))
                .thenThrow(new com.fasterxml.jackson.core.JsonProcessingException("broken") { });
        UserProfileHandler failingHandler = new UserProfileHandler(
                organizationMapper, organizationMemberMapper, resourceService,
                mock(online.longlian.app.service.rbac.OrgRbacService.class), userMapper,
                organizationMembershipService, failingMapper);
        assertThatThrownBy(() -> failingHandler.replaceConfig(new UserConfigParamsBO(1L, Map.of("k", "v"))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("用户配置序列化失败");
    }

    @Test
    void shouldResetPasswordAndConsumeEmailCode() {
        UserResetPasswordParamsBO params = resetPasswordParams();
        OneTimePassword otp = OneTimePassword.builder().id(10L).build();
        User user = User.builder().id(1L).email(params.getEmail()).password("old-hash").build();
        when(otpServiceFactory.get(OTPType.EmailVerify)).thenReturn(emailVerifyService);
        when(emailVerifyService.getValid(any(OTPValidateContextBO.class))).thenReturn(otp);
        when(userMapper.selectOne(any())).thenReturn(user);
        when(passwordEncoder.encode("new-password")).thenReturn("new-hash");

        runWithTransactionCommit(() -> service.resetPassword(params));

        ArgumentCaptor<OTPValidateContextBO> validateCaptor = ArgumentCaptor.forClass(OTPValidateContextBO.class);
        verify(emailVerifyService).getValid(validateCaptor.capture());
        assertThat(validateCaptor.getValue().getTarget()).isEqualTo("user@example.com");
        assertThat(validateCaptor.getValue().getCode()).isEqualTo("A1B2C3");
        assertThat(validateCaptor.getValue().getBusinessType()).isEqualTo(EmailVerifyBusinessType.FORGOT_PASSWORD);
        assertThat(user.getPassword()).isEqualTo("new-hash");
        assertPasswordUpdatedAndRevokedTokens(1L);
        verify(sessionService).clearUserSessionCache(1L);
        verify(emailVerifyService).use(argThat(context -> context.getOtpId().equals(10L)));
    }

    @Test
    void shouldFailResetPasswordWhenUserDoesNotExist() {
        when(otpServiceFactory.get(OTPType.EmailVerify)).thenReturn(emailVerifyService);
        when(emailVerifyService.getValid(any(OTPValidateContextBO.class)))
                .thenReturn(OneTimePassword.builder().id(10L).build());
        when(userMapper.selectOne(any())).thenReturn(null);

        assertThatThrownBy(() -> service.resetPassword(resetPasswordParams()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.USER_NOT_EXIT.getCode());

        verify(userMapper, never()).updateById(any(User.class));
        verify(emailVerifyService, never()).use(any(OTPUseContextBO.class));
        verify(sessionService, never()).clearUserSessionCache(any());
        verify(tokenBlacklistService, never()).blacklistAllUserTokens(any(), any(), any());
    }

    @Test
    void shouldChangePasswordWhenOldPasswordMatches() {
        User user = User.builder().id(1L).password("old-hash").build();
        when(userMapper.selectById(1L)).thenReturn(user);
        when(passwordEncoder.matches("123456", "old-hash")).thenReturn(true);
        when(passwordEncoder.encode("new-password")).thenReturn("new-hash");

        runWithTransactionCommit(() -> service.changePassword(UserChangePasswordParamsBO.builder()
                .userId(1L).oldPassword("123456").newPassword("new-password").build()));

        assertThat(user.getPassword()).isEqualTo("new-hash");
        assertPasswordUpdatedAndRevokedTokens(1L);
        verify(sessionService).clearUserSessionCache(1L);
        verify(otpServiceFactory, never()).get(any());
    }

    /** 登录缓存必须等事务提交后再清，否则并发请求会用旧数据把缓存填回。 */
    @Test
    void shouldClearLoginCacheOnlyAfterPasswordChangeCommit() {
        when(userMapper.selectById(1L)).thenReturn(User.builder().id(1L).password("old-hash").build());
        when(passwordEncoder.matches("123456", "old-hash")).thenReturn(true);
        when(passwordEncoder.encode("new-password")).thenReturn("new-hash");

        TransactionSynchronizationManager.initSynchronization();
        try {
            service.changePassword(UserChangePasswordParamsBO.builder()
                    .userId(1L).oldPassword("123456").newPassword("new-password").build());

            verify(sessionService, never()).clearUserSessionCache(anyLong());
            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
            verify(sessionService).clearUserSessionCache(1L);
            verify(tokenBlacklistService).blacklistAllUserTokens(TokenType.User, 1L, "密码变更");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shouldRejectPasswordChangeWhenUserDoesNotExist() {
        when(userMapper.selectById(1L)).thenReturn(null);

        assertThatThrownBy(() -> service.changePassword(UserChangePasswordParamsBO.builder()
                .userId(1L).oldPassword("123456").newPassword("new-password").build()))
                .isInstanceOf(AppException.class)
                .extracting("code")
                .isEqualTo(ResultCode.USER_NOT_EXIT.getCode());

        verify(sessionService, never()).clearUserSessionCache(any());
        verify(userMapper, never()).updateById(any(User.class));
        verify(tokenBlacklistService, never()).blacklistAllUserTokens(any(), any(), any());
    }

    @Test
    void shouldRejectPasswordChangeWhenOldPasswordDoesNotMatch() {
        when(userMapper.selectById(1L)).thenReturn(User.builder().id(1L).password("old-hash").build());
        when(passwordEncoder.matches("wrong-password", "old-hash")).thenReturn(false);

        assertThatThrownBy(() -> service.changePassword(UserChangePasswordParamsBO.builder()
                .userId(1L).oldPassword("wrong-password").newPassword("new-password").build()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("原密码错误")
                .extracting("code")
                .isEqualTo(ResultCode.OPERATION_FAIL.getCode());

        verify(passwordEncoder, never()).encode(anyString());
        verify(userMapper, never()).updateById(any(User.class));
        verify(sessionService, never()).clearUserSessionCache(any());
        verify(tokenBlacklistService, never()).blacklistAllUserTokens(any(), any(), any());
    }

    @Test
    void shouldBindEmailAndConsumeCodeWithoutRevokingRefreshSessions() {
        when(userMapper.selectById(1L)).thenReturn(User.builder().id(1L).build());
        when(otpServiceFactory.get(OTPType.EmailVerify)).thenReturn(emailVerifyService);
        when(emailVerifyService.getValid(any(OTPValidateContextBO.class)))
                .thenReturn(OneTimePassword.builder().id(10L).build());
        when(userMapper.update(isNull(), any())).thenReturn(1);

        runWithTransactionCommit(() -> service.bindEmail(bindEmailParams()));

        ArgumentCaptor<OTPValidateContextBO> validateCaptor = ArgumentCaptor.forClass(OTPValidateContextBO.class);
        verify(emailVerifyService).getValid(validateCaptor.capture());
        assertThat(validateCaptor.getValue().getBusinessType()).isEqualTo(EmailVerifyBusinessType.BIND_EMAIL);
        assertThat(validateCaptor.getValue().getTarget()).isEqualTo("bind@example.com");
        assertThat(validateCaptor.getValue().getCode()).isEqualTo("A1B2C3");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<User>> updateCaptor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(userMapper).update(isNull(), updateCaptor.capture());
        assertThat(updateCaptor.getValue().getSqlSet()).contains("email");
        verify(emailVerifyService).use(argThat(context -> context.getOtpId().equals(10L)));
        verify(sessionService).clearUserSessionCache(1L);
        verify(sessionService, never()).revokeRefreshSessions(any());
        verify(tokenBlacklistService, never()).blacklistAllUserTokens(any(), any(), any());
    }

    @Test
    void shouldRejectBindEmailWhenCurrentEmailIsNotBlankWithoutConsumingCode() {
        when(userMapper.selectById(1L)).thenReturn(User.builder().id(1L).email("kept@example.com").build());

        assertThatThrownBy(() -> service.bindEmail(bindEmailParams()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("邮箱已绑定")
                .extracting("code")
                .isEqualTo(ResultCode.OPERATION_FAIL.getCode());

        verify(otpServiceFactory, never()).get(any());
        verify(emailVerifyService, never()).use(any());
        verify(userMapper, never()).update(any(), any());
        verify(sessionService, never()).revokeRefreshSessions(any());
        verify(sessionService, never()).clearUserSessionCache(any());
    }

    @Test
    void shouldRejectBindEmailWhenUpdateMatchesNoRow() {
        when(userMapper.selectById(1L)).thenReturn(User.builder().id(1L).build());
        when(otpServiceFactory.get(OTPType.EmailVerify)).thenReturn(emailVerifyService);
        when(emailVerifyService.getValid(any(OTPValidateContextBO.class)))
                .thenReturn(OneTimePassword.builder().id(10L).build());
        when(userMapper.update(isNull(), any())).thenReturn(0);

        assertThatThrownBy(() -> service.bindEmail(bindEmailParams()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("邮箱已绑定")
                .extracting("code")
                .isEqualTo(ResultCode.OPERATION_FAIL.getCode());

        verify(emailVerifyService, never()).use(any());
        verify(sessionService, never()).clearUserSessionCache(any());
        verify(sessionService, never()).revokeRefreshSessions(any());
    }

    @Test
    void shouldRejectBindEmailWhenEmailUniqueIndexConflicts() {
        when(userMapper.selectById(1L)).thenReturn(User.builder().id(1L).build());
        when(otpServiceFactory.get(OTPType.EmailVerify)).thenReturn(emailVerifyService);
        when(emailVerifyService.getValid(any(OTPValidateContextBO.class)))
                .thenReturn(OneTimePassword.builder().id(10L).build());
        when(userMapper.update(isNull(), any()))
                .thenThrow(new org.springframework.dao.DuplicateKeyException("uk_email"));

        assertThatThrownBy(() -> service.bindEmail(bindEmailParams()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("邮箱已存在")
                .extracting("code")
                .isEqualTo(ResultCode.OPERATION_FAIL.getCode());

        verify(emailVerifyService, never()).use(any());
        verify(sessionService, never()).revokeRefreshSessions(any());
    }


    @Test
    void shouldFailRegisterWhenUsernameAlreadyExists() {
        stubRegisterValidation();
        when(userMapper.selectOne(any())).thenReturn(User.builder().id(1L).build());

        assertThatThrownBy(() -> service.registerAndJoinOrganizationByInvite(registerParams()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("用户名已存在");
    }

    @Test
    void shouldFailRegisterWhenEmailAlreadyExists() {
        stubRegisterValidation();
        when(userMapper.selectOne(any())).thenReturn(null, User.builder().id(1L).build());

        assertThatThrownBy(() -> service.registerAndJoinOrganizationByInvite(registerParams()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("邮箱已存在");
    }

    @Test
    void shouldFailRegisterWhenJoinInviteDoesNotExist() {
        stubRegisterValidation();
        stubJoinInvite();
        when(organizationJoinOtpMapper.selectOne(any())).thenReturn(null);

        assertThatThrownBy(() -> service.registerAndJoinOrganizationByInvite(registerParams()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("邀请码不存在");
    }

    /** 目标组织不存在时不写入申请，也不消耗验证码。 */
    @Test
    void shouldRejectRegistrationForMissingOrganization() {
        stubRegisterValidation();
        stubJoinInvite();
        when(organizationJoinOtpMapper.selectOne(any())).thenReturn(
                OrganizationJoinOtp.builder().otpId(20L).orgId(30L).build());

        assertThatThrownBy(() -> service.registerAndJoinOrganizationByInvite(registerParams()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.OPERATION_FAIL.getCode());
        verifyNoInteractions(groupApplicationMapper);
        verify(emailVerifyService, never()).use(any());
        verify(joinInviteService, never()).use(any());
    }

    /** 禁用组织不得接受注册申请，也不能消耗验证码。 */
    @Test
    void shouldRejectRegistrationForDisabledOrganization() {
        stubRegisterValidation();
        stubJoinInvite();
        when(organizationJoinOtpMapper.selectOne(any())).thenReturn(
                OrganizationJoinOtp.builder().otpId(20L).orgId(30L).build());
        when(organizationMapper.selectOne(any())).thenReturn(
                Organization.builder().id(30L).status(Status.DISABLED).build());

        assertThatThrownBy(() -> service.registerAndJoinOrganizationByInvite(registerParams()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.OPERATION_FAIL.getCode());
        verifyNoInteractions(groupApplicationMapper);
        verify(emailVerifyService, never()).use(any());
        verify(joinInviteService, never()).use(any());
    }


    @Test
    void shouldBindReplacementAvatarWithoutDeprecatingPrevious() {
        when(userMapper.selectById(1L)).thenReturn(User.builder().id(1L).avatarFileId(10L).build());
        UserUpdateMyInfoParamsBO params = UserUpdateMyInfoParamsBO.builder()
                .userId(1L).nickname("user").avatarFileId(20L).build();

        service.updateMyInfo(params);

        verify(resourceService).bindBizResource(argThat(resource -> resource.getResourceId().equals(20L)
                && resource.getBizId().equals(1L)
                && "avatar".equals(resource.getBizType())
                && resource.getOrgId() == null));
    }

    @Test
    void shouldKeepCurrentAvatarWhenFileIdIsUnchanged() {
        when(userMapper.selectById(1L)).thenReturn(User.builder().id(1L).avatarFileId(10L).build());
        UserUpdateMyInfoParamsBO params = UserUpdateMyInfoParamsBO.builder()
                .userId(1L).nickname("user").avatarFileId(10L).build();

        service.updateMyInfo(params);
        verify(resourceService, never()).bindBizResource(any());
    }

    /** 只更新昵称时不传头像，不能清空或重新绑定现有头像。 */
    @Test
    void shouldKeepAvatarWhenNicknameUpdateOmitsAvatarFileId() {
        UserUpdateMyInfoParamsBO params = UserUpdateMyInfoParamsBO.builder()
                .userId(1L).nickname("新昵称").build();

        service.updateMyInfo(params);

        verify(userMapper, never()).selectById(any());
        verifyNoInteractions(resourceService);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<User>> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(userMapper).update(isNull(), captor.capture());
        assertThat(captor.getValue().getSqlSet()).contains("nickname").doesNotContain("avatar_file_id");
    }

    @Test
    void registerAndJoinOrganizationStoresInviteIdOnApplication() {
        UserRegisterByInviteParamsBO params = UserRegisterByInviteParamsBO.builder()
                .inviteCode("JOIN01").username("newuser").password("password")
                .nickname("New User").email("new@example.com").code("EMAIL1")
                .build();
        OneTimePassword emailOtp = OneTimePassword.builder().id(10L).build();
        OneTimePassword inviteOtp = OneTimePassword.builder().id(20L).build();
        when(otpServiceFactory.get(OTPType.EmailVerify)).thenReturn(emailVerifyService);
        when(otpServiceFactory.get(OTPType.OrganizationUserInvite)).thenReturn(joinInviteService);
        when(emailVerifyService.getValid(any(OTPValidateContextBO.class))).thenReturn(emailOtp);
        when(joinInviteService.getValid(any(OTPValidateContextBO.class))).thenReturn(inviteOtp);
        when(userMapper.selectOne(any())).thenReturn(null);
        when(groupApplicationMapper.selectOne(any())).thenReturn(null);
        when(organizationJoinOtpMapper.selectOne(any())).thenReturn(
                OrganizationJoinOtp.builder().otpId(20L).orgId(30L).build());
        when(organizationMapper.selectOne(any())).thenReturn(
                Organization.builder().id(30L).status(Status.ENABLED).build());
        when(passwordEncoder.encode("password")).thenReturn("hashed-password");
        doAnswer(invocation -> {
            invocation.getArgument(0, online.longlian.app.pojo.entity.GroupApplication.class).setId(123L);
            return 1;
        }).when(groupApplicationMapper).insert(any(GroupApplication.class));

        service.registerAndJoinOrganizationByInvite(params);

        ArgumentCaptor<GroupApplication> applicationCaptor = ArgumentCaptor.forClass(GroupApplication.class);
        verify(groupApplicationMapper).insert(applicationCaptor.capture());
        assertThat(applicationCaptor.getValue().getOtpId()).isEqualTo(20L);
        assertThat(applicationCaptor.getValue().getUserId()).isNull();
        assertThat(applicationCaptor.getValue().getPasswordHash()).isEqualTo("hashed-password");
        verify(userMapper, never()).insert(any(User.class));
        verify(joinInviteService).use(argThat(context -> context.getOtpId().equals(20L)
                && context.getUserId() == null));
        verify(emailVerifyService).use(argThat(context -> context.getOtpId().equals(10L)));
    }
    @Test
    void shouldNotUpdateDefaultOrgWhenMembershipRejected() {
        when(organizationMembershipService.requireEnabledMember(1L, 2L))
                .thenThrow(new AppException(ResultCode.OPERATION_FAIL, "您不是该组织成员"));

        assertThatThrownBy(() -> service.switchOrg(UserSwitchOrgParamsBO.builder().userId(1L).orgId(2L).build()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("您不是该组织成员");

        verify(userMapper, never()).update(any(), any());
        verifyNoInteractions(sessionService);
    }

    @Test
    void shouldUpdateDefaultOrgOnceWhenMembershipEnabled() {
        when(organizationMembershipService.requireEnabledMember(1L, 2L)).thenReturn(
                OrganizationMember.builder().id(9L).orgId(2L).userId(1L).orgRole("ORG_ADMIN").status(Status.ENABLED).build());
        when(organizationMapper.selectById(2L)).thenReturn(Organization.builder().id(2L).name("组织2").build());

        UserSwitchOrgResultBO result = service.switchOrg(UserSwitchOrgParamsBO.builder().userId(1L).orgId(2L).build());

        assertThat(result.getId()).isEqualTo(2L);
        assertThat(result.getRole()).isEqualTo("ORG_ADMIN");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<User>> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(userMapper).update(isNull(), captor.capture());
        String sqlSet = captor.getValue().getSqlSet();
        if (sqlSet != null) {
            assertThat(sqlSet).contains("default_org_id");
        }
        verifyNoInteractions(sessionService);
    }
    @Test
    void shouldReturnNoRoleWhenMembershipRoleIsBlank() {
        when(organizationMembershipService.requireEnabledMember(1L, 2L)).thenReturn(
                OrganizationMember.builder().id(9L).orgId(2L).userId(1L).orgRole(" ").status(Status.ENABLED).build());
        when(organizationMapper.selectById(2L)).thenReturn(Organization.builder().id(2L).name("组织2").build());

        UserSwitchOrgResultBO result = service.switchOrg(UserSwitchOrgParamsBO.builder().userId(1L).orgId(2L).build());

        assertThat(result.getRole()).isNull();
    }
    @Test
    void shouldRejectMissingUserAndEmptyOrganizationList() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), OrganizationMember.class);
        when(userMapper.selectById(1L)).thenReturn(null);
        when(organizationMemberMapper.selectList(any())).thenReturn(List.of());

        assertThatThrownBy(() -> service.getMyInfo(1L))
                .isInstanceOf(AppException.class)
                .hasMessage("用户不存在");
        assertThat(service.getMyOrganizations(1L)).isEmpty();
    }

    /** 组织列表过滤禁用组织，按资源 ID 匹配头像，并带回当前成员角色；没有头像的组织保留空值。 */
    @Test
    void shouldListEnabledOrganizationsWithMatchingAvatars() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), OrganizationMember.class);
        when(organizationMemberMapper.selectList(any())).thenReturn(List.of(
                OrganizationMember.builder().orgId(10L).orgRole("ORG_OWNER").build(),
                OrganizationMember.builder().orgId(20L).orgRole("ORG_USER").build(),
                OrganizationMember.builder().orgId(30L).orgRole("ORG_ADMIN").build()));
        when(organizationMapper.selectBatchIds(any())).thenReturn(List.of(
                Organization.builder().id(10L).name("with avatar").status(Status.ENABLED).avatarFileId(100L).build(),
                Organization.builder().id(20L).name("disabled").status(Status.DISABLED).avatarFileId(200L).build(),
                Organization.builder().id(30L).name("without avatar").status(Status.ENABLED).build()));
        when(resourceService.getResourceReadUrls(List.of(100L))).thenReturn(Map.of(
                100L, new ResourceReadUrlGetResultBO("https://cdn.example/avatar.png", 10L, "avatar.png")));

        assertThat(service.getMyOrganizations(1L))
                .extracting("id", "name", "avatarUrl", "role")
                .containsExactly(
                        org.assertj.core.api.Assertions.tuple(10L, "with avatar",
                                "https://cdn.example/avatar.png?eo-img.resize=w/64/h/64", "ORG_OWNER"),
                        org.assertj.core.api.Assertions.tuple(30L, "without avatar", null, "ORG_ADMIN"));
    }

    @Test
    void shouldResolveDisplayNamesAndSkipAvatarBatchWhenNoOrgHasAvatar() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), OrganizationMember.class);
        assertThat(service.displayNames(null)).isEmpty();
        assertThat(service.displayNames(List.of())).isEmpty();
        assertThat(service.displayNames(java.util.Collections.singletonList(null))).isEmpty();

        when(userMapper.selectList(any())).thenReturn(List.of(
                User.builder().id(1L).nickname("昵称").username("u1").build(),
                User.builder().id(2L).nickname(" ").username("u2").build(),
                User.builder().id(3L).nickname("").username("").build()));
        assertThat(service.displayNames(List.of(1L, 2L, 3L, 4L, 1L)))
                .containsExactly(
                        Map.entry(1L, "昵称"),
                        Map.entry(2L, "u2"),
                        Map.entry(3L, "3"),
                        Map.entry(4L, "4"));

        when(organizationMemberMapper.selectList(any())).thenReturn(List.of(
                OrganizationMember.builder().orgId(10L).orgRole("ORG_OWNER").build(),
                OrganizationMember.builder().orgId(10L).orgRole("ORG_USER").build()));
        when(organizationMapper.selectBatchIds(any())).thenReturn(List.of(
                Organization.builder().id(10L).name("plain").status(Status.ENABLED).build()));

        assertThat(service.getMyOrganizations(1L))
                .extracting("id", "name", "avatarUrl", "role")
                .containsExactly(org.assertj.core.api.Assertions.tuple(10L, "plain", null, "ORG_OWNER"));
        verify(resourceService, never()).getResourceReadUrls(any());
    }

    @Test
    void shouldResizeCurrentUserAvatar() {
        when(userMapper.selectById(1L)).thenReturn(User.builder().id(1L).username("u").avatarFileId(9L).build());
        when(resourceService.getResourceReadUrl(9L))
                .thenReturn("https://cdn.example/avatar.png?token=abc&t=1");

        UserGetMyInfoResultBO info = service.getMyInfo(1L);

        assertThat(info.getAvatarUrl())
                .isEqualTo("https://cdn.example/avatar.png?token=abc&t=1&eo-img.resize=w/64/h/64");
    }

    @Test
    void shouldIncludeAvatarWhenSwitchingToOrganizationWithAvatar() {
        when(organizationMembershipService.requireEnabledMember(1L, 2L)).thenReturn(
                OrganizationMember.builder().id(9L).orgId(2L).userId(1L).orgRole("ORG_ADMIN").status(Status.ENABLED).build());
        when(organizationMapper.selectById(2L)).thenReturn(
                Organization.builder().id(2L).name("组织2").avatarFileId(5L).build());
        when(resourceService.getResourceReadUrl(5L)).thenReturn("http://avatar");

        UserSwitchOrgResultBO result = service.switchOrg(UserSwitchOrgParamsBO.builder().userId(1L).orgId(2L).build());

        assertThat(result.getAvatarUrl()).isEqualTo("http://avatar?eo-img.resize=w/64/h/64");
    }

    @Test
    void shouldRejectCreateOrganizationWhenNameIsBlank() {
        stubRegisterValidation();
        when(otpServiceFactory.get(OTPType.OrganizationInvite)).thenReturn(joinInviteService);
        when(joinInviteService.getValid(any(OTPValidateContextBO.class))).thenReturn(OneTimePassword.builder().id(20L).build());

        assertThatThrownBy(() -> service.registerAndCreateOrganizationByInvite(registerParams()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("组织名称不能为空");
    }

    @Test
    void shouldAssignOwnerWhenRegisteringAndCreatingOrganization() {
        stubRegisterValidation();
        when(otpServiceFactory.get(OTPType.OrganizationInvite)).thenReturn(joinInviteService);
        when(joinInviteService.getValid(any(OTPValidateContextBO.class))).thenReturn(OneTimePassword.builder().id(20L).build());
        when(passwordEncoder.encode(any())).thenReturn("hash");
        UserRegisterByInviteParamsBO params = registerParams();
        params.setOrgName("测试组织");

        service.registerAndCreateOrganizationByInvite(params);

        ArgumentCaptor<OrganizationMember> memberCaptor = ArgumentCaptor.forClass(OrganizationMember.class);
        verify(organizationMemberMapper).insert(memberCaptor.capture());
        assertThat(memberCaptor.getValue().getOrgRole()).isEqualTo("ORG_OWNER");
    }

    @Test
    void shouldRejectJoinRegistrationWhenApplicationIsAlreadyPending() {
        stubRegisterValidation();
        stubJoinInvite();
        when(organizationJoinOtpMapper.selectOne(any())).thenReturn(
                OrganizationJoinOtp.builder().otpId(20L).orgId(30L).build());
        when(organizationMapper.selectOne(any())).thenReturn(
                Organization.builder().id(30L).status(Status.ENABLED).build());
        when(groupApplicationMapper.selectOne(any())).thenReturn(GroupApplication.builder().id(1L).build());

        assertThatThrownBy(() -> service.registerAndJoinOrganizationByInvite(registerParams()))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("您已提交过入组申请");
    }




    private void assertPasswordUpdatedAndRevokedTokens(long userId) {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<User>> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(userMapper).update(isNull(), captor.capture());
        assertThat(captor.getValue().getSqlSet()).contains("password");
        verify(userMapper, never()).updateById(any(User.class));
        var order = inOrder(sessionService, tokenBlacklistService);
        order.verify(sessionService).revokeRefreshSessions(userId);
        order.verify(tokenBlacklistService).blacklistAllUserTokens(TokenType.User, userId, "密码变更");
    }

    private void runWithTransactionCommit(Runnable action) {
        TransactionSynchronizationManager.initSynchronization();
        try {
            action.run();
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(TransactionSynchronization::afterCommit);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }


    @Test
    void shouldConvertDuplicateRegistrationInsertToBusinessFailureWithoutConsumingCodes() {
        stubRegisterValidation();
        stubJoinInvite();
        when(organizationJoinOtpMapper.selectOne(any())).thenReturn(
                OrganizationJoinOtp.builder().otpId(20L).orgId(30L).build());
        when(organizationMapper.selectOne(any())).thenReturn(
                Organization.builder().id(30L).status(Status.ENABLED).build());
        when(groupApplicationMapper.insert(any(GroupApplication.class)))
                .thenThrow(new org.springframework.dao.DuplicateKeyException("pending registration"));
        assertThatThrownBy(() -> service.registerAndJoinOrganizationByInvite(registerParams()))
                .isInstanceOf(AppException.class).extracting("code").isEqualTo(ResultCode.OPERATION_FAIL.getCode());
        verify(emailVerifyService, never()).use(any());
        verify(joinInviteService, never()).use(any());
        verify(userMapper, never()).insert(any(User.class));
        verifyNoInteractions(adminReviewNotificationPublisher);
    }

    @Test
    void shouldNotifyAdministratorsAfterJoinApplicationIsInserted() {
        stubRegisterValidation();
        stubJoinInvite();
        when(organizationJoinOtpMapper.selectOne(any())).thenReturn(
                OrganizationJoinOtp.builder().otpId(20L).orgId(30L).build());
        when(organizationMapper.selectOne(any())).thenReturn(
                Organization.builder().id(30L).status(Status.ENABLED).build());
        when(groupApplicationMapper.selectOne(any())).thenReturn(null);
        when(groupApplicationMapper.insert(any(GroupApplication.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, GroupApplication.class).setId(77L);
            return 1;
        });

        service.registerAndJoinOrganizationByInvite(registerParams());

        verify(adminReviewNotificationPublisher).publish(eq(30L), eq(InboxNotificationKind.JOIN_APPLICATION),
                eq(77L), any(), isNull());
    }

    @Test
    void shouldBatchLoadEmailNotificationRecipientsHandlingNullsDuplicatesAndMissingRows() {
        assertThat(service.getEmailNotificationRecipients(null)).isEmpty();
        assertThat(service.getEmailNotificationRecipients(List.of())).isEmpty();
        assertThat(service.getEmailNotificationRecipients(java.util.Collections.singletonList(null))).isEmpty();

        when(userMapper.selectBatchIds(List.of(1L, 2L, 3L))).thenReturn(List.of(
                User.builder().id(1L).email("a@example.com").config("{\"emailNotificationsEnabled\":false}").build(),
                User.builder().id(2L).email("b@example.com").config(null).build()));

        var recipients = service.getEmailNotificationRecipients(java.util.Arrays.asList(1L, null, 2L, 1L, 3L));
        assertThat(recipients).containsOnlyKeys(1L, 2L);
        assertThat(recipients.get(1L).isEmailNotificationsEnabled()).isFalse();
        assertThat(recipients.get(2L).getEmail()).isEqualTo("b@example.com");
        assertThat(recipients.get(2L).isEmailNotificationsEnabled()).isTrue();

        when(userMapper.selectBatchIds(List.of(99L))).thenReturn(List.of());
        assertThat(service.getEmailNotificationRecipients(List.of(99L))).isEmpty();
    }

    private void stubRegisterValidation() {
        when(otpServiceFactory.get(OTPType.EmailVerify)).thenReturn(emailVerifyService);
        when(emailVerifyService.getValid(any(OTPValidateContextBO.class))).thenReturn(OneTimePassword.builder().id(10L).build());
        when(userMapper.selectOne(any())).thenReturn(null);
    }

    private void stubJoinInvite() {
        when(otpServiceFactory.get(OTPType.OrganizationUserInvite)).thenReturn(joinInviteService);
        when(joinInviteService.getValid(any(OTPValidateContextBO.class))).thenReturn(OneTimePassword.builder().id(20L).build());
    }

    private UserRegisterByInviteParamsBO registerParams() {
        return UserRegisterByInviteParamsBO.builder()
                .inviteCode("JOIN01")
                .username("newuser")
                .password("password")
                .nickname("New User")
                .email("new@example.com")
                .code("EMAIL1")
                .build();
    }

    private UserResetPasswordParamsBO resetPasswordParams() {
        return UserResetPasswordParamsBO.builder()
                .email("user@example.com")
                .code("A1B2C3")
                .password("new-password")
                .build();
    }

    private UserBindEmailParamsBO bindEmailParams() {
        return UserBindEmailParamsBO.builder()
                .userId(1L)
                .email("bind@example.com")
                .code("A1B2C3")
                .build();
    }
}
