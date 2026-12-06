package online.longlian.app.service.organization.member;

import org.springframework.dao.DuplicateKeyException;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.constants.InviteConstants;
import online.longlian.app.common.enumeration.MyTaskBucket;
import online.longlian.app.common.enumeration.OrgPermission;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.*;
import online.longlian.app.pojo.bo.workflow.mytask.ClaimedTaskLoadParamsBO;
import online.longlian.app.pojo.bo.workflow.mytask.ClaimedTaskLoadResultBO;
import online.longlian.app.pojo.bo.common.OTPGenerateContextBO;
import online.longlian.app.pojo.entity.OneTimePassword;
import online.longlian.app.pojo.bo.organization.member.OrgAdminApplicationInfoResultBO;
import online.longlian.app.pojo.bo.organization.member.OrgAdminApplicationListParamsBO;
import online.longlian.app.pojo.bo.organization.member.OrgAdminGenerateJoinOrgInviteCodeParamsBO;
import online.longlian.app.pojo.bo.organization.member.OrgAdminGenerateJoinOrgInviteCodeResultBO;
import online.longlian.app.pojo.bo.organization.member.OrgAdminJoinInviteCodeListParamsBO;
import online.longlian.app.pojo.bo.organization.member.OrgAdminJoinInviteCodeResultBO;
import online.longlian.app.pojo.bo.organization.member.OrgAdminRevokeJoinInviteCodeParamsBO;
import online.longlian.app.pojo.bo.organization.member.OrgMemberBaseTaskSubmitCountParamsBO;
import online.longlian.app.pojo.bo.organization.member.OrgMemberBaseTaskSubmitCountResultBO;
import online.longlian.app.pojo.bo.organization.member.OrgMemberChangeStatusParamsBO;
import online.longlian.app.pojo.bo.organization.member.OrgMemberClaimedTaskParamsBO;
import online.longlian.app.pojo.bo.organization.member.OrgMemberClaimedTaskResultBO;
import online.longlian.app.pojo.bo.organization.member.OrgMemberInfoResultBO;
import online.longlian.app.pojo.bo.organization.member.OrgMemberListParamsBO;
import online.longlian.app.pojo.bo.organization.member.OrgMemberChangeRoleParamsBO;
import online.longlian.app.pojo.bo.organization.member.OrgAdminReviewApplicationParamsBO;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.entity.*;
import online.longlian.app.usecase.mytask.ClaimedTaskLoadService;
import online.longlian.app.infra.lock.LockService;
import online.longlian.app.infra.otp.OneTimePasswordService;
import online.longlian.app.infra.otp.OTPServiceFactory;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgRoleBriefBO;
import online.longlian.app.service.rbac.OrgRbacService;
import online.longlian.app.service.rbac.OrgRoleService;
import online.longlian.common.enumeration.OTPStatus;
import online.longlian.common.enumeration.OTPType;
import online.longlian.common.enumeration.Status;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;


@Service
@RequiredArgsConstructor
public class OrganizationMemberService {

    private static final DateTimeFormatter DEFAULT_DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern(InviteConstants.DEFAULT_DATE_TIME_PATTERN);

    private final Clock clock;
    private final GroupApplicationMapper groupApplicationMapper;
    private final OrganizationMemberMapper organizationMemberMapper;
    private final OrganizationJoinOtpMapper organizationJoinOtpMapper;
    private final OneTimePasswordMapper oneTimePasswordMapper;
    private final OneTimePasswordService oneTimePasswordService;
    private final OTPServiceFactory otpServiceFactory;

    private final MemberQueryBuilder memberQueryBuilder;
    private final MemberAssembler memberAssembler;
    private final ApplicationReviewHandler applicationReviewHandler;
    private final MemberStatusHandler memberStatusHandler;
    private final MemberSubmissionHandler memberSubmissionHandler;
    private final ClaimedTaskLoadService claimedTaskLoadService;
    private final LockService lockService;
    private final PlatformTransactionManager transactionManager;
    private final OrgRbacService orgRbacService;
    private final OrgRoleService orgRoleService;

    public PageResultBO<OrgAdminApplicationInfoResultBO> listApplications(@NonNull OrgAdminApplicationListParamsBO params) {
        LambdaQueryWrapper<GroupApplication> queryWrapper = memberQueryBuilder.buildApplicationListQuery(params);
        Page<GroupApplication> page = new Page<>(params.getPage().getPageNum(), params.getPage().getPageSize());
        Page<GroupApplication> applicationPage = groupApplicationMapper.selectPage(page, queryWrapper);
        List<GroupApplication> applications = applicationPage.getRecords();
        if (applications.isEmpty()) {
            return new PageResultBO<>(Collections.emptyList(), applicationPage.getTotal());
        }
        return new PageResultBO<>(memberAssembler.assembleApplications(applications), applicationPage.getTotal());
    }

    @Transactional(rollbackFor = Exception.class)
    public void reviewApplication(@NonNull OrgAdminReviewApplicationParamsBO params) {
        try {
            GroupApplication application = groupApplicationMapper.selectOne(
                    new LambdaQueryWrapper<GroupApplication>()
                            .eq(GroupApplication::getId, params.getApplicationId())
                            .last("FOR UPDATE"));
            applicationReviewHandler.review(application, params.getOrgId(), params.getApplicationStatus(),
                    params.getReviewerId(), params.getReviewRemark(), LocalDateTime.now(clock));
        } catch (DuplicateKeyException e) {
            throw new AppException(ResultCode.OPERATION_FAIL, "用户名、邮箱或成员关系已被占用");
        }
    }

    public PageResultBO<OrgMemberInfoResultBO> listMembers(@NonNull OrgMemberListParamsBO params) {
        LambdaQueryWrapper<OrganizationMember> queryWrapper = memberQueryBuilder.buildMemberListQuery(params);
        Page<OrganizationMember> page = new Page<>(params.getPage().getPageNum(), params.getPage().getPageSize());
        Page<OrganizationMember> memberPage = organizationMemberMapper.selectPage(page, queryWrapper);
        List<OrganizationMember> members = memberPage.getRecords();
        if (members.isEmpty()) {
            return new PageResultBO<>(Collections.emptyList(), memberPage.getTotal());
        }
        return new PageResultBO<>(memberAssembler.assembleMembers(params.getOrgId(), members), memberPage.getTotal());
    }

    public void changeMemberStatus(@NonNull OrgMemberChangeStatusParamsBO params) {
        changeMemberUnderLock(params.getOrgId(), () -> {
            OrganizationMember operator = requireEnabledOperatorWithPermission(
                    params.getOrgId(), params.getOperatorUserId(), OrgPermission.MEMBERS);
            OrganizationMember member = memberStatusHandler.getAndValidateMember(params.getMemberId(), params.getOrgId());
            boolean targetHasAssignedRoles = orgRbacService.hasAnyAssignedRole(params.getOrgId(), member.getId());
            memberStatusHandler.validateCanChangeStatus(operator, member, params.getStatus(), targetHasAssignedRoles);
            memberStatusHandler.updateMemberStatus(member, params.getStatus());
        });
    }

    /**
     * 调整成员在当前组织内的基础角色（兼容旧接口）。只有所有者可以操作，且不能改动或分配所有者。
     */
    public void changeMemberRole(@NonNull OrgMemberChangeRoleParamsBO params) {
        changeMemberUnderLock(params.getOrgId(), () -> {
            requireEnabledOperator(params.getOrgId(), params.getOperatorUserId(), InviteConstants.ROLE_ORG_OWNER);
            if (InviteConstants.ROLE_ORG_OWNER.equals(params.getOrgRole().name())) {
                throw new AppException(ResultCode.OPERATION_FAIL, "不能分配组织所有者");
            }
            OrganizationMember member = memberStatusHandler.getAndValidateMember(params.getMemberId(), params.getOrgId());
            if (InviteConstants.ROLE_ORG_OWNER.equals(member.getOrgRole())) {
                throw new AppException(ResultCode.OPERATION_FAIL, "不能修改组织所有者的角色");
            }

            updateMemberRole(member.getId(), params.getOrgRole().name());
            if (InviteConstants.ROLE_ORG_ADMIN.equals(params.getOrgRole().name())) {
                var defaultRole = orgRoleService.initializeDefaultAdminRole(params.getOrgId());
                orgRbacService.assignMemberRoles(params.getOrgId(), member.getId(), List.of(defaultRole.getId()));
            } else {
                orgRbacService.assignMemberRoles(params.getOrgId(), member.getId(), List.of());
            }
        });
    }

    /**
     * 覆盖设置成员在当前组织内绑定的自定义角色（多选）。仅组织所有者可操作。
     */
    public List<OrgRoleBriefBO> assignMemberRoles(Long orgId, Long operatorUserId, Long memberId, List<Long> roleIds) {
        try (LockService.Lock lock = lockService.tryAcquireOrThrow(
                "org:member:role:" + orgId, 0, TimeUnit.SECONDS)) {
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);
            transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            return transaction.execute(status -> {
                requireEnabledOperator(orgId, operatorUserId, InviteConstants.ROLE_ORG_OWNER);
                return orgRbacService.assignMemberRoles(orgId, memberId, roleIds);
            });
        }
    }

    /**
     * 锁必须先于事务内的首次读取，并保持到事务提交；否则并发请求可能沿用锁前建立的旧快照。
     */
    private void changeMemberUnderLock(Long orgId, Runnable mutation) {
        try (LockService.Lock lock = lockService.tryAcquireOrThrow(
                "org:member:role:" + orgId, 0, TimeUnit.SECONDS)) {
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);
            transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            transaction.executeWithoutResult(status -> mutation.run());
        }
    }

    private OrganizationMember requireEnabledOperatorWithPermission(Long orgId, Long operatorUserId, OrgPermission permission) {
        OrganizationMember operator = organizationMemberMapper.findEnabledByUserIdAndOrgId(operatorUserId, orgId);
        if (operator == null || !orgRbacService.hasAnyPermission(orgId, operator, List.of(permission))) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "当前用户无权调整组织成员");
        }
        return operator;
    }

    /**
     * 入口鉴权可能早于角色被改掉，修改前必须按数据库中的当前身份重新授权。
     */
    private void requireEnabledOperator(Long orgId, Long operatorUserId, String... allowedRoles) {
        OrganizationMember operator = organizationMemberMapper.selectOne(new LambdaQueryWrapper<OrganizationMember>()
                .eq(OrganizationMember::getOrgId, orgId)
                .eq(OrganizationMember::getUserId, operatorUserId));
        if (operator == null || operator.getStatus() != Status.ENABLED || !hasRole(operator.getOrgRole(), allowedRoles)) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "当前用户无权调整组织成员");
        }
    }

    private boolean hasRole(String role, String... allowedRoles) {
        for (String allowedRole : allowedRoles) {
            if (allowedRole.equals(role)) {
                return true;
            }
        }
        return false;
    }

    public OrgMemberBaseTaskSubmitCountResultBO getMemberBaseTaskSubmitCounts(OrgMemberBaseTaskSubmitCountParamsBO params) {
        OrganizationMember member = requireMemberInOrg(params.getMemberId(), params.getOrgId());
        return memberSubmissionHandler.getSubmitCounts(member);
    }

    public OrgMemberClaimedTaskResultBO getMemberClaimedTasks(OrgMemberClaimedTaskParamsBO params) {
        OrganizationMember member = requireMemberInOrg(params.getMemberId(), params.getOrgId());
        List<ClaimedTaskLoadResultBO> tasks = claimedTaskLoadService.listClaimedTasks(
                ClaimedTaskLoadParamsBO.builder()
                        .orgId(member.getOrgId())
                        .assigneeIds(List.of(member.getUserId()))
                        .build());
        int waitingCount = (int) tasks.stream()
                .filter(task -> task.getBucket() == MyTaskBucket.WAITING)
                .count();
        return OrgMemberClaimedTaskResultBO.builder()
                .memberId(member.getId())
                .userId(member.getUserId())
                .totalCount(tasks.size())
                .submittableCount(tasks.size() - waitingCount)
                .waitingCount(waitingCount)
                .list(tasks)
                .build();
    }

    /**
     * 成员必须属于操作者所在组织，否则不暴露其任务数据。
     */
    private OrganizationMember requireMemberInOrg(Long memberId, Long orgId) {
        OrganizationMember member = organizationMemberMapper.selectById(memberId);
        if (member == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "成员不存在");
        }
        if (!orgId.equals(member.getOrgId())) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "无权操作该成员");
        }
        return member;
    }

    public OrgAdminGenerateJoinOrgInviteCodeResultBO generateJoinOrgInviteCode(@NonNull OrgAdminGenerateJoinOrgInviteCodeParamsBO params) {
        OneTimePassword otp = otpServiceFactory.get(OTPType.OrganizationUserInvite).generate(
                OTPGenerateContextBO.builder()
                        .creatorId(params.getCreatorId())
                        .orgId(params.getOrgId())
                        .expiredAt(params.getExpiredAt())
                        .maxUses(params.getMaxUses())
                        .build()
        );
        OrganizationJoinOtp joinOtp = organizationJoinOtpMapper.selectOne(
                new LambdaQueryWrapper<OrganizationJoinOtp>()
                        .eq(OrganizationJoinOtp::getOtpId, otp.getId())
                        .last("LIMIT 1")
        );
        return OrgAdminGenerateJoinOrgInviteCodeResultBO.builder()
                .id(joinOtp.getId())
                .inviteCode(otp.getCode())
                .maxUses(otp.getMaxUses())
                .expiredAt(otp.getExpiredAt())
                .build();
    }

    public PageResultBO<OrgAdminJoinInviteCodeResultBO> listJoinInviteCodes(@NonNull OrgAdminJoinInviteCodeListParamsBO params) {
        OTPStatus status = parseInviteStatus(params.getStatus());
        Page<OrgAdminJoinInviteCodeResultBO> invitePage = organizationJoinOtpMapper.selectActiveJoinInviteCodePage(
                new Page<>(params.getPage().getPageNum(), params.getPage().getPageSize()),
                params.getOrgId(),
                status,
                OTPStatus.USED,
                OTPType.OrganizationUserInvite,
                LocalDateTime.now(clock));
        return new PageResultBO<>(invitePage.getRecords(), invitePage.getTotal());
    }

    public void revokeJoinInviteCode(@NonNull OrgAdminRevokeJoinInviteCodeParamsBO params) {
        OrganizationJoinOtp joinOtp = organizationJoinOtpMapper.selectById(params.getInviteId());
        if (joinOtp == null || !params.getOrgId().equals(joinOtp.getOrgId())) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "邀请码不存在");
        }
        OneTimePassword otp = oneTimePasswordMapper.selectById(joinOtp.getOtpId());
        if (otp == null || otp.getBizType() != OTPType.OrganizationUserInvite) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "邀请码不存在");
        }
        if (isExpired(otp)) {
            throw new AppException(ResultCode.OPERATION_FAIL, "邀请码已过期");
        }
        if (otp.getStatus() != OTPStatus.PENDING || isExhausted(otp)) {
            throw new AppException(ResultCode.OPERATION_FAIL, "邀请码已用尽，不能失效");
        }
        if (!oneTimePasswordService.revokeOTP(otp.getId())) {
            throw new AppException(ResultCode.OPERATION_FAIL, "邀请码已过期");
        }
    }

    private OTPStatus parseInviteStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return OTPStatus.valueOf(status);
        } catch (IllegalArgumentException ex) {
            throw new AppException(ResultCode.PARAM_ERROR, "邀请码状态不正确");
        }
    }

    private boolean isExpired(OneTimePassword otp) {
        return otp.getExpiredAt() != null && !otp.getExpiredAt().isAfter(LocalDateTime.now(clock));
    }

    private boolean isExhausted(OneTimePassword otp) {
        if (otp.getMaxUses() == null) {
            return false;
        }
        int useCount = otp.getUseCount() == null ? 0 : otp.getUseCount();
        return useCount >= otp.getMaxUses();
    }

    private void updateMemberRole(Long memberId, String orgRole) {
        organizationMemberMapper.update(null,
                new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<OrganizationMember>()
                        .eq(OrganizationMember::getId, memberId)
                        .set(OrganizationMember::getOrgRole, orgRole)
                        .set(OrganizationMember::getUpdatedAt, LocalDateTime.now(clock)));
    }

}
