package online.longlian.app.service.organization.member;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.constants.InviteConstants;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.OrganizationMemberMapper;
import online.longlian.app.pojo.entity.OrganizationMember;
import online.longlian.common.enumeration.Status;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * 处理成员启用/禁用操作。
 */
@Component
@RequiredArgsConstructor
class MemberStatusHandler {

    private final OrganizationMemberMapper organizationMemberMapper;
    private final Clock clock;

    public OrganizationMember getAndValidateMember(Long memberId, Long orgId) {
        OrganizationMember member = organizationMemberMapper.selectById(memberId);
        if (member == null || !orgId.equals(member.getOrgId())) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "成员不存在");
        }
        return member;
    }

    public void validateCanChangeStatus(OrganizationMember operator,
                                        OrganizationMember member,
                                        Status targetStatus,
                                        boolean targetHasAssignedRoles) {
        if (targetStatus != Status.DISABLED) {
            return;
        }
        if (InviteConstants.ROLE_ORG_OWNER.equals(member.getOrgRole())) {
            throw new AppException(ResultCode.OPERATION_FAIL, "管理员不可被禁用");
        }
        if (operator != null && member.getUserId() != null && member.getUserId().equals(operator.getUserId())) {
            throw new AppException(ResultCode.OPERATION_FAIL, "不能禁用自己");
        }
        if (targetHasAssignedRoles || InviteConstants.ROLE_ORG_ADMIN.equals(member.getOrgRole())) {
            throw new AppException(ResultCode.OPERATION_FAIL, "管理员不可被禁用");
        }
    }

    public void updateMemberStatus(OrganizationMember member, Status status) {
        organizationMemberMapper.update(null,
                new LambdaUpdateWrapper<OrganizationMember>()
                        .eq(OrganizationMember::getId, member.getId())
                        .ne(OrganizationMember::getStatus, status)
                        .set(OrganizationMember::getStatus, status)
                        .set(OrganizationMember::getUpdatedAt, LocalDateTime.now(clock)));
    }
}
