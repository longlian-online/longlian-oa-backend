package online.longlian.app.service.organization.member;

import lombok.RequiredArgsConstructor;
import online.longlian.app.pojo.bo.workflow.mytask.ClaimedTaskLoadParamsBO;
import online.longlian.app.pojo.bo.workflow.mytask.ClaimedTaskLoadResultBO;
import online.longlian.app.pojo.bo.common.UserSummaryBO;
import online.longlian.app.pojo.bo.organization.member.OrgAdminApplicationInfoResultBO;
import online.longlian.app.pojo.bo.organization.member.OrgMemberInfoResultBO;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgRoleBriefBO;
import online.longlian.app.pojo.entity.GroupApplication;
import online.longlian.app.pojo.entity.OrganizationMember;
import online.longlian.app.service.rbac.OrgRbacService;
import online.longlian.app.usecase.mytask.ClaimedTaskLoadService;
import online.longlian.app.service.user.UserSummaryResolver;
import online.longlian.common.enumeration.ApplicationType;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 将实体列表转换为 BO 列表，负责批量回填关联数据（用户信息、头像 URL）。
 */
@Component
@RequiredArgsConstructor
class MemberAssembler {

    private final UserSummaryResolver userSummaryResolver;
    private final ClaimedTaskLoadService claimedTaskLoadService;
    private final OrgRbacService orgRbacService;

    public List<OrgMemberInfoResultBO> assembleMembers(Long orgId, List<OrganizationMember> members) {
        if (members.isEmpty()) {
            return Collections.emptyList();
        }

        List<Long> userIds = members.stream()
                .map(OrganizationMember::getUserId)
                .distinct()
                .toList();
        Map<Long, UserSummaryBO> userMap = userSummaryResolver.resolveByIds(userIds);

        // 当前接取任务数由任务域提供，批量取回后按接取人聚合，避免成员查询里再写任务统计 SQL
        Map<Long, Long> claimedCountByUser = claimedTaskLoadService.listClaimedTasks(
                        ClaimedTaskLoadParamsBO.builder().orgId(orgId).assigneeIds(userIds).build())
                .stream()
                .collect(Collectors.groupingBy(ClaimedTaskLoadResultBO::getAssigneeId, Collectors.counting()));

        Map<Long, List<OrgRoleBriefBO>> rolesByMember = orgRbacService.listMemberRolesMap(
                orgId, members.stream().map(OrganizationMember::getId).toList());

        return members.stream()
                .map(member -> toMemberInfoResult(member, userMap, claimedCountByUser, rolesByMember))
                .toList();
    }

    public List<OrgAdminApplicationInfoResultBO> assembleApplications(List<GroupApplication> applications) {
        if (applications.isEmpty()) {
            return Collections.emptyList();
        }

        List<Long> existingUserIds = applications.stream()
                .filter(app -> app.getApplicationType() == ApplicationType.EXISTING_USER)
                .map(GroupApplication::getUserId)
                .filter(userId -> userId != null && userId > 0)
                .distinct()
                .toList();

        Map<Long, UserSummaryBO> existingUserMap = userSummaryResolver.resolveByIds(existingUserIds);

        return applications.stream()
                .map(application -> toApplicationInfoResult(application, existingUserMap))
                .toList();
    }

    private OrgMemberInfoResultBO toMemberInfoResult(OrganizationMember member,
                                                     Map<Long, UserSummaryBO> userMap,
                                                     Map<Long, Long> claimedCountByUser,
                                                     Map<Long, List<OrgRoleBriefBO>> rolesByMember) {
        UserSummaryBO user = userMap.get(member.getUserId());
        return OrgMemberInfoResultBO.builder()
                .id(member.getId())
                .userId(member.getUserId())
                .nickname(user != null ? user.nickname() : null)
                .staffName(member.getStaffName())
                .username(user != null ? user.username() : null)
                .avatarUrl(user != null ? user.avatarUrl() : null)
                .joinedAt(member.getJoinedAt())
                .lastSubmittedAt(member.getLastSubmittedAt())
                .submitCount(member.getSubmitCount())
                .claimedTaskCount(claimedCountByUser.getOrDefault(member.getUserId(), 0L).intValue())
                .orgRole(member.getOrgRole())
                .roles(rolesByMember.getOrDefault(member.getId(), List.of()))
                .status(member.getStatus())
                .build();
    }

    private OrgAdminApplicationInfoResultBO toApplicationInfoResult(GroupApplication application, Map<Long, UserSummaryBO> existingUserMap) {
        OrgAdminApplicationInfoResultBO.OrgAdminApplicationInfoResultBOBuilder builder = OrgAdminApplicationInfoResultBO.builder()
                .id(application.getId())
                .userId(application.getUserId())
                .appliedAt(application.getCreatedAt());
        UserSummaryBO user = existingUserMap.get(application.getUserId());
        if (user != null) {
            builder.nickname(user.nickname())
                    .username(user.username())
                    .avatarUrl(user.avatarUrl());
        } else {
            builder.nickname(application.getNickname())
                    .username(application.getUsername());
        }
        return builder.build();
    }
}
