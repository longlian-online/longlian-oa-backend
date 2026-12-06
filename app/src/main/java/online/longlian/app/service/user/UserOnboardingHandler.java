package online.longlian.app.service.user;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.constants.InviteConstants;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.infra.event.DomainEvent;
import online.longlian.app.infra.event.DomainEventBus;
import online.longlian.app.infra.event.DomainEventPayloads;
import online.longlian.app.infra.webhook.WebhookEventCatalog;
import online.longlian.app.mapper.GroupApplicationMapper;
import online.longlian.app.mapper.OrganizationJoinOtpMapper;
import online.longlian.app.mapper.OrganizationMapper;
import online.longlian.app.mapper.OrganizationMemberMapper;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.bo.user.UserGetJoinOrgInviteInfoParamsBO;
import online.longlian.app.pojo.bo.user.UserGetJoinOrgInviteInfoResultBO;
import online.longlian.app.pojo.bo.user.UserRegisterByInviteParamsBO;
import online.longlian.app.pojo.bo.common.OTPUseContextBO;
import online.longlian.app.pojo.bo.common.OTPValidateContextBO;
import online.longlian.app.pojo.entity.GroupApplication;
import online.longlian.app.pojo.entity.OneTimePassword;
import online.longlian.app.pojo.entity.Organization;
import online.longlian.app.pojo.entity.OrganizationJoinOtp;
import online.longlian.app.pojo.entity.OrganizationMember;
import online.longlian.app.pojo.entity.User;
import online.longlian.app.service.rbac.OrgRoleService;
import online.longlian.app.usecase.notification.AdminReviewNotificationPublisher;
import online.longlian.app.infra.otp.OTPServiceFactory;
import online.longlian.common.enumeration.ApplicationStatus;
import online.longlian.common.enumeration.ApplicationType;
import online.longlian.common.enumeration.EmailVerifyBusinessType;
import online.longlian.common.enumeration.InboxNotificationKind;
import online.longlian.common.enumeration.OTPType;
import online.longlian.common.enumeration.Status;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * 用户注册建组、申请入组与邀请码信息查询处理。
 */
@Component
@RequiredArgsConstructor
public class UserOnboardingHandler {

    private final PasswordEncoder passwordEncoder;
    private final OrganizationMapper organizationMapper;
    private final OrganizationMemberMapper organizationMemberMapper;
    private final OrganizationJoinOtpMapper organizationJoinOtpMapper;
    private final GroupApplicationMapper groupApplicationMapper;
    private final UserMapper userMapper;
    private final OTPServiceFactory otpServiceFactory;
    private final DomainEventBus domainEventBus;
    private final Clock clock;
    private final AdminReviewNotificationPublisher adminReviewNotificationPublisher;
    private final OrgRoleService orgRoleService;

    @Transactional(rollbackFor = Exception.class)
    void registerAndCreateOrganizationByInvite(UserRegisterByInviteParamsBO params) {
        OneTimePassword emailOtp = validateRegisterRequest(params);
        OneTimePassword inviteOtp = otpServiceFactory.get(OTPType.OrganizationInvite).getValid(
                OTPValidateContextBO.builder().code(params.getInviteCode()).build());
        if (params.getOrgName() == null || params.getOrgName().isBlank()) {
            throw new AppException(ResultCode.PARAM_ERROR, "组织名称不能为空");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        User user = createUser(params, now);

        Organization organization = Organization.builder()
                .name(params.getOrgName().trim())
                .status(Status.ENABLED)
                .creatorId(user.getId())
                .createdAt(now)
                .updatedAt(now)
                .build();
        organizationMapper.insert(organization);

        OrganizationMember organizationMember = OrganizationMember.builder()
                .orgId(organization.getId())
                .userId(user.getId())
                .orgRole(InviteConstants.ROLE_ORG_OWNER)
                .joinedAt(now)
                .submitCount(0)
                .status(Status.ENABLED)
                .createdAt(now)
                .updatedAt(now)
                .build();
        organizationMemberMapper.insert(organizationMember);
        orgRoleService.initializeDefaultAdminRole(organization.getId());

        user.setDefaultOrgId(organization.getId());
        userMapper.updateById(user);

        otpServiceFactory.get(OTPType.EmailVerify).use(
                OTPUseContextBO.builder().otpId(emailOtp.getId()).build());
        otpServiceFactory.get(OTPType.OrganizationInvite).use(
                OTPUseContextBO.builder()
                        .otpId(inviteOtp.getId())
                        .userId(user.getId())
                        .orgId(organization.getId())
                        .build());
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    void registerAndJoinOrganizationByInvite(UserRegisterByInviteParamsBO params) {
        OneTimePassword emailOtp = validateRegisterRequest(params);
        OneTimePassword inviteOtp = otpServiceFactory.get(OTPType.OrganizationUserInvite).getValid(
                OTPValidateContextBO.builder().code(params.getInviteCode()).build());
        Organization organization = getJoinTargetOrganization(inviteOtp, true);

        // 组织锁串行化申请提交，READ_COMMITTED 保证查重读取最新已提交状态。
        boolean hasPendingApplication = groupApplicationMapper.selectOne(
                new LambdaQueryWrapper<GroupApplication>()
                        .select(GroupApplication::getId)
                        .eq(GroupApplication::getOrgId, organization.getId())
                        .eq(GroupApplication::getEmail, params.getEmail())
                        .eq(GroupApplication::getStatus, ApplicationStatus.PENDING)
                        .last("LIMIT 1")
        ) != null;
        if (hasPendingApplication) {
            throw new AppException(ResultCode.OPERATION_FAIL, "您已提交过入组申请，请等待审核");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        GroupApplication groupApplication = GroupApplication.builder()
                .orgId(organization.getId())
                .otpId(inviteOtp.getId())
                .passwordHash(passwordEncoder.encode(params.getPassword()))
                .status(ApplicationStatus.PENDING)
                .applicationType(ApplicationType.REGISTER)
                .username(params.getUsername())
                .nickname(params.getNickname())
                .email(params.getEmail())
                .createdAt(now)
                .updatedAt(now)
                .build();
        insertJoinApplication(groupApplication);

        otpServiceFactory.get(OTPType.EmailVerify).use(
                OTPUseContextBO.builder().otpId(emailOtp.getId()).build());
        otpServiceFactory.get(OTPType.OrganizationUserInvite).use(
                OTPUseContextBO.builder().otpId(inviteOtp.getId()).build());
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    void joinOrganizationByInvite(Long userId, String inviteCode) {
        OneTimePassword inviteOtp = otpServiceFactory.get(OTPType.OrganizationUserInvite).getValid(
                OTPValidateContextBO.builder().code(inviteCode).build());
        Organization organization = getJoinTargetOrganization(inviteOtp, true);

        // 查重只读已提交状态，不锁申请索引，避免阻塞审批的状态更新。
        boolean hasPendingApplication = groupApplicationMapper.selectOne(
                new LambdaQueryWrapper<GroupApplication>()
                        .select(GroupApplication::getId)
                        .eq(GroupApplication::getOrgId, organization.getId())
                        .eq(GroupApplication::getUserId, userId)
                        .eq(GroupApplication::getStatus, ApplicationStatus.PENDING)
                        .last("LIMIT 1")
        ) != null;
        if (hasPendingApplication) {
            throw new AppException(ResultCode.OPERATION_FAIL, "您已提交过入组申请，请等待审核");
        }

        OrganizationMember existedMember = organizationMemberMapper.selectOne(
                new LambdaQueryWrapper<OrganizationMember>()
                        .eq(OrganizationMember::getUserId, userId)
                        .eq(OrganizationMember::getOrgId, organization.getId())
                        .last("LIMIT 1")
        );
        if (existedMember != null) {
            if (existedMember.getStatus() == Status.ENABLED) {
                throw new AppException(ResultCode.OPERATION_FAIL, "您已加入该组织");
            }
            throw new AppException(ResultCode.OPERATION_FAIL, "您在该组织中的成员状态已被禁用");
        }

        User user = userMapper.selectById(userId);

        LocalDateTime now = LocalDateTime.now(clock);
        GroupApplication groupApplication = GroupApplication.builder()
                .orgId(organization.getId())
                .otpId(inviteOtp.getId())
                .userId(userId)
                .status(ApplicationStatus.PENDING)
                .applicationType(ApplicationType.EXISTING_USER)
                .username(user.getUsername())
                .nickname(user.getNickname())
                .email(user.getEmail())
                .createdAt(now)
                .updatedAt(now)
                .build();
        insertJoinApplication(groupApplication);

        otpServiceFactory.get(OTPType.OrganizationUserInvite).use(
                OTPUseContextBO.builder()
                        .otpId(inviteOtp.getId())
                        .userId(userId)
                        .build());
    }

    UserGetJoinOrgInviteInfoResultBO getJoinOrgInviteInfo(UserGetJoinOrgInviteInfoParamsBO params) {
        OneTimePassword inviteOtp = otpServiceFactory.get(OTPType.OrganizationUserInvite).getValid(
                OTPValidateContextBO.builder().code(params.getInviteCode()).build());
        Organization organization = getJoinTargetOrganization(inviteOtp, false);
        return UserGetJoinOrgInviteInfoResultBO.builder()
                .orgId(organization.getId())
                .orgName(organization.getName())
                .build();
    }

    private void insertJoinApplication(GroupApplication application) {
        try {
            groupApplicationMapper.insert(application);
        } catch (DuplicateKeyException e) {
            throw new AppException(ResultCode.OPERATION_FAIL, "您已提交过入组申请，请等待审核");
        }
        adminReviewNotificationPublisher.publish(application.getOrgId(), InboxNotificationKind.JOIN_APPLICATION,
                application.getId(), application.getCreatedAt(), application.getUserId());
        publishJoinAppliedEvent(application);
    }

    private void publishJoinAppliedEvent(GroupApplication application) {
        java.util.Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("applicationId", Long.toString(application.getId()));
        payload.put("applicationType", application.getApplicationType() == ApplicationType.REGISTER ? "register" : "join");
        payload.put("username", application.getUsername());
        payload.put("nickname", DomainEventPayloads.normalizeNickname(application.getNickname()));
        domainEventBus.publish(DomainEvent.builder()
                .orgId(application.getOrgId())
                .eventType(WebhookEventCatalog.MEMBER_JOIN_APPLIED)
                .actorId(application.getUserId())
                .actorNickname(DomainEventPayloads.normalizeNickname(application.getNickname()))
                .resourceType("group_application")
                .resourceId(application.getId())
                .payload(payload)
                .occurredAt(application.getCreatedAt())
                .build());
    }

    private OneTimePassword validateRegisterRequest(UserRegisterByInviteParamsBO params) {
        OneTimePassword emailOtp = otpServiceFactory.get(OTPType.EmailVerify).getValid(
                OTPValidateContextBO.builder()
                        .code(params.getCode())
                        .target(params.getEmail())
                        .businessType(EmailVerifyBusinessType.REGISTER)
                        .build());
        if (userMapper.selectOne(new LambdaQueryWrapper<User>().eq(User::getUsername, params.getUsername())) != null) {
            throw new AppException(ResultCode.OPERATION_FAIL, "用户名已存在");
        }
        if (userMapper.selectOne(new LambdaQueryWrapper<User>().eq(User::getEmail, params.getEmail())) != null) {
            throw new AppException(ResultCode.OPERATION_FAIL, "邮箱已存在");
        }
        return emailOtp;
    }

    private Organization getJoinTargetOrganization(OneTimePassword inviteOtp, boolean lock) {
        OrganizationJoinOtp joinOtp = organizationJoinOtpMapper.selectOne(
                new LambdaQueryWrapper<OrganizationJoinOtp>()
                        .eq(OrganizationJoinOtp::getOtpId, inviteOtp.getId())
                        .last("LIMIT 1")
        );
        if (joinOtp == null) {
            throw new AppException(ResultCode.OPERATION_FAIL, "邀请码不存在");
        }
        Organization organization;
        if (lock) {
            // 提交申请按组织串行化查重与写入；邀请码展示无需加锁。
            organization = organizationMapper.selectOne(new LambdaQueryWrapper<Organization>()
                    .eq(Organization::getId, joinOtp.getOrgId())
                    .last("FOR UPDATE"));
        } else {
            organization = organizationMapper.selectById(joinOtp.getOrgId());
        }
        if (organization == null) {
            throw new AppException(ResultCode.OPERATION_FAIL, "组织不存在");
        }
        if (organization.getStatus() != Status.ENABLED) {
            throw new AppException(ResultCode.OPERATION_FAIL, "组织已被禁用");
        }
        return organization;
    }

    private User createUser(UserRegisterByInviteParamsBO params, LocalDateTime now) {
        User user = User.builder()
                .username(params.getUsername())
                .password(passwordEncoder.encode(params.getPassword()))
                .nickname(params.getNickname())
                .email(params.getEmail())
                .status(Status.ENABLED)
                .createdAt(now)
                .updatedAt(now)
                .defaultOrgId(0L)
                .build();
        userMapper.insert(user);
        return user;
    }
}
