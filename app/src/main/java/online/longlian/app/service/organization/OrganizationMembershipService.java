package online.longlian.app.service.organization;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.constants.InviteConstants;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.OrganizationMapper;
import online.longlian.app.mapper.OrganizationMemberMapper;
import online.longlian.app.mapper.ProjectWorkshopMapper;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.entity.Organization;
import online.longlian.app.pojo.entity.OrganizationMember;
import online.longlian.app.pojo.entity.User;
import online.longlian.app.pojo.bo.common.DefaultOrganizationResultBO;
import online.longlian.app.pojo.bo.common.OrganizationMemberProfileResultBO;
import online.longlian.app.pojo.bo.common.OrganizationMemberDetailsResultBO;
import online.longlian.app.pojo.bo.organization.MyOrgProfileResultBO;
import online.longlian.app.pojo.bo.organization.UpdateMyOrgProfileParamsBO;
import online.longlian.common.enumeration.Status;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;


@Service
@RequiredArgsConstructor
public class OrganizationMembershipService {

    private static final int MAX_STAFF_NAME_LENGTH = 50;

    private final OrganizationMapper organizationMapper;
    private final OrganizationMemberMapper organizationMemberMapper;
    private final UserMapper userMapper;
    private final Clock clock;
    private final ProjectWorkshopMapper projectWorkshopMapper;

    public OrganizationMember requireEnabledMember(Long userId, Long orgId) {
        if (orgId == null) {
            throw new AppException(ResultCode.OPERATION_FAIL, "组织不能为空");
        }
        if (orgId <= 0) {
            throw new AppException(ResultCode.OPERATION_FAIL, "组织ID不合法");
        }

        Organization organization = organizationMapper.selectById(orgId);
        if (organization == null) {
            throw new AppException(ResultCode.OPERATION_FAIL, "组织不存在");
        }
        if (organization.getStatus() != Status.ENABLED) {
            throw new AppException(ResultCode.OPERATION_FAIL, "组织已被禁用");
        }

        OrganizationMember organizationMember = organizationMemberMapper.selectOne(
                new LambdaQueryWrapper<OrganizationMember>()
                        .eq(OrganizationMember::getUserId, userId)
                        .eq(OrganizationMember::getOrgId, orgId)
                        .last("LIMIT 1")
        );
        if (organizationMember == null) {
            throw new AppException(ResultCode.OPERATION_FAIL, "您不是该组织成员");
        }
        if (organizationMember.getStatus() != Status.ENABLED) {
            throw new AppException(ResultCode.OPERATION_FAIL, "您在该组织中的成员状态已被禁用");
        }
        return organizationMember;
    }

    public OrganizationMember requireAssignableMember(Long userId, Long orgId) {
        if (userId == null || userId <= 0) {
            throw new AppException(ResultCode.PARAM_ERROR, "组员不能为空");
        }
        Organization organization = organizationMapper.selectById(orgId);
        if (organization == null || organization.getStatus() != Status.ENABLED) {
            throw new AppException(ResultCode.OPERATION_FAIL, "组织不可用");
        }
        OrganizationMember member = organizationMemberMapper.selectOne(
                new LambdaQueryWrapper<OrganizationMember>()
                        .eq(OrganizationMember::getUserId, userId)
                        .eq(OrganizationMember::getOrgId, orgId)
                        .last("LIMIT 1"));
        if (member == null) {
            throw new AppException(ResultCode.PARAM_ERROR, "所选组员不是当前组织成员");
        }
        if (member.getStatus() != Status.ENABLED) {
            throw new AppException(ResultCode.OPERATION_FAIL, "所选组员已被禁用");
        }
        return member;
    }

    public List<OrganizationMemberProfileResultBO> listEnabledMembers(Long orgId) {
        return listEnabledMembers(orgId, null);
    }

    public List<OrganizationMemberProfileResultBO> listEnabledMembers(Long orgId, Long projectId) {
        List<OrganizationMember> members = organizationMemberMapper.selectList(
                new LambdaQueryWrapper<OrganizationMember>()
                        .eq(OrganizationMember::getOrgId, orgId)
                        .eq(OrganizationMember::getStatus, Status.ENABLED));
        if (members.isEmpty()) {
            return List.of();
        }
        Set<Long> joinedUserIds = projectId == null
                ? null
                : Set.copyOf(projectWorkshopMapper.selectJoinedUserIdsInOrgProject(orgId, projectId));
        List<Long> userIds = members.stream().map(OrganizationMember::getUserId).distinct().toList();
        Map<Long, User> users = userMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        Comparator<OrganizationMemberProfileResultBO> comparator = Comparator
                .comparing((OrganizationMemberProfileResultBO bo) -> !Boolean.TRUE.equals(bo.projectMember()))
                .thenComparing(OrganizationMemberProfileResultBO::nickname, Comparator.nullsLast(String::compareTo))
                .thenComparing(OrganizationMemberProfileResultBO::userId);
        return members.stream()
                .map(member -> users.get(member.getUserId()))
                .filter(Objects::nonNull)
                .map(user -> new OrganizationMemberProfileResultBO(
                        user.getId(),
                        displayName(user),
                        joinedUserIds == null ? null : joinedUserIds.contains(user.getId())))
                .sorted(comparator)
                .toList();
    }

    public List<Long> listEnabledAdministratorIds(Long orgId) {
        return organizationMemberMapper.selectList(new LambdaQueryWrapper<OrganizationMember>()
                        .select(OrganizationMember::getUserId)
                        .eq(OrganizationMember::getOrgId, orgId)
                        .eq(OrganizationMember::getStatus, Status.ENABLED)
                        .in(OrganizationMember::getOrgRole, InviteConstants.ROLE_ORG_OWNER, InviteConstants.ROLE_ORG_ADMIN))
                .stream()
                .map(OrganizationMember::getUserId)
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .toList();
    }

    public List<OrganizationMemberDetailsResultBO> listMemberProfiles(Long orgId, List<Long> userIds) {
        if (userIds.isEmpty()) {
            return List.of();
        }
        List<Long> memberIds = organizationMemberMapper.selectList(
                new LambdaQueryWrapper<OrganizationMember>()
                        .eq(OrganizationMember::getOrgId, orgId)
                        .in(OrganizationMember::getUserId, userIds))
                .stream().map(OrganizationMember::getUserId).distinct().toList();
        if (memberIds.isEmpty()) {
            return List.of();
        }
        return userMapper.selectBatchIds(memberIds).stream()
                .map(user -> new OrganizationMemberDetailsResultBO(user.getId(), displayName(user), user.getAvatarFileId()))
                .sorted(Comparator.comparing(OrganizationMemberDetailsResultBO::userId))
                .toList();
    }

    public Set<Long> filterEnabledMemberUserIds(Long orgId, Collection<Long> userIds) {
        Set<Long> enabledInOrg = organizationMemberMapper.findEnabledUserIdsInOrg(orgId, userIds);
        if (enabledInOrg.isEmpty()) {
            return Set.of();
        }
        return userMapper.selectBatchIds(enabledInOrg).stream()
                .filter(user -> user.getStatus() == Status.ENABLED)
                .map(User::getId)
                .collect(Collectors.toSet());
    }

    public boolean isEnabledAdministrator(Long userId, Long orgId) {
        if (userId == null || orgId == null || orgId <= 0) {
            return false;
        }
        Organization organization = organizationMapper.selectById(orgId);
        if (organization == null || organization.getStatus() != Status.ENABLED) {
            return false;
        }
        return organizationMemberMapper.selectCount(new LambdaQueryWrapper<OrganizationMember>()
                .eq(OrganizationMember::getUserId, userId)
                .eq(OrganizationMember::getOrgId, orgId)
                .eq(OrganizationMember::getStatus, Status.ENABLED)
                .in(OrganizationMember::getOrgRole,
                        InviteConstants.ROLE_ORG_OWNER, InviteConstants.ROLE_ORG_ADMIN)) > 0;
    }

    private String displayName(User user) {
        if (StringUtils.hasText(user.getNickname())) {
            return user.getNickname().trim();
        }
        return user.getUsername();
    }

    public MyOrgProfileResultBO getMyOrgProfile(Long userId, Long orgId) {
        OrganizationMember member = requireEnabledMember(userId, orgId);
        return MyOrgProfileResultBO.builder()
                .memberId(member.getId())
                .orgId(member.getOrgId())
                .orgRole(member.getOrgRole())
                .staffName(member.getStaffName())
                .joinedAt(member.getJoinedAt())
                .build();
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateMyOrgProfile(UpdateMyOrgProfileParamsBO params) {
        OrganizationMember member = requireEnabledMember(params.getUserId(), params.getOrgId());
        String normalizedStaffName = normalizeStaffName(params.getStaffName());
        organizationMemberMapper.updateStaffName(member.getId(), normalizedStaffName, LocalDateTime.now(clock));
    }

    public Map<Long, String> getStaffNameMap(Long orgId, Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<OrganizationMember> members = organizationMemberMapper.selectStaffNamesByOrgIdAndUserIds(orgId, userIds);
        if (members.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, String> result = new HashMap<>(members.size());
        for (OrganizationMember member : members) {
            if (member.getUserId() != null && member.getStaffName() != null) {
                result.put(member.getUserId(), member.getStaffName());
            }
        }
        return result;
    }

    private String normalizeStaffName(String staffName) {
        if (staffName == null) {
            return null;
        }
        String trimmed = staffName.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_STAFF_NAME_LENGTH) {
            throw new AppException(ResultCode.PARAM_ERROR, "Staff 署名不能超过 " + MAX_STAFF_NAME_LENGTH + " 个字符");
        }
        return trimmed;
    }

    public DefaultOrganizationResultBO findDefault(Long userId) {
        User user = userMapper.selectById(userId);
        Long defaultOrgId = user == null ? null : user.getDefaultOrgId();
        if (defaultOrgId == null || defaultOrgId <= 0) {
            return new DefaultOrganizationResultBO(null, null);
        }
        OrganizationMember member = findEnabledMember(userId, defaultOrgId);
        String orgRole = member != null && StringUtils.hasText(member.getOrgRole()) ? member.getOrgRole() : null;
        return new DefaultOrganizationResultBO(defaultOrgId, orgRole);
    }

    /**
     * 默认组织当前不可用时返回 null。调用方不得因此改选其他组织。
     */
    private OrganizationMember findEnabledMember(Long userId, Long orgId) {
        Organization organization = organizationMapper.selectById(orgId);
        if (organization == null || organization.getStatus() != Status.ENABLED) {
            return null;
        }
        return organizationMemberMapper.selectOne(
                new LambdaQueryWrapper<OrganizationMember>()
                        .eq(OrganizationMember::getUserId, userId)
                        .eq(OrganizationMember::getOrgId, orgId)
                        .eq(OrganizationMember::getStatus, Status.ENABLED)
                        .last("LIMIT 1")
        );
    }
}
