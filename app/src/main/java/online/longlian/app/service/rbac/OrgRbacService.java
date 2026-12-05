package online.longlian.app.service.rbac;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.constants.InviteConstants;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.OrgMemberRoleMapper;
import online.longlian.app.mapper.OrgPermissionMapper;
import online.longlian.app.mapper.OrgRoleMapper;
import online.longlian.app.mapper.OrganizationMapper;
import online.longlian.app.mapper.OrganizationMemberMapper;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgRoleBriefBO;
import online.longlian.app.pojo.entity.OrgMemberRole;
import online.longlian.app.pojo.entity.OrgRole;
import online.longlian.app.pojo.entity.Organization;
import online.longlian.app.pojo.entity.OrganizationMember;
import online.longlian.common.enumeration.Status;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class OrgRbacService {

    public static final String PERM_PLANNING_OVERRIDE = "org:planning-override";
    public static final String PERM_APPLICATIONS = "org:applications";
    public static final String PERM_DELETION_REQUESTS = "org:deletion-requests";

    private final OrgPermissionMapper orgPermissionMapper;
    private final OrgRoleMapper orgRoleMapper;
    private final OrgMemberRoleMapper orgMemberRoleMapper;
    private final OrganizationMapper organizationMapper;
    private final OrganizationMemberMapper organizationMemberMapper;
    private final Clock clock;

    public boolean isOwner(OrganizationMember member) {
        return member != null && InviteConstants.ROLE_ORG_OWNER.equals(member.getOrgRole());
    }

    public boolean hasAnyPermission(Long orgId, OrganizationMember member, Collection<String> codes) {
        if (orgId == null || member == null || codes == null || codes.isEmpty()) {
            return false;
        }
        if (isOwner(member)) {
            return orgPermissionMapper.existsEnabledByCodes(codes);
        }
        return orgMemberRoleMapper.countMatchingEnabledPermissionsForMember(orgId, member.getId(), codes) > 0;
    }

    public boolean hasPermission(Long orgId, Long userId, String code) {
        if (orgId == null || orgId <= 0 || userId == null || code == null || code.isBlank()) {
            return false;
        }
        Organization organization = organizationMapper.selectById(orgId);
        if (organization == null || organization.getStatus() != Status.ENABLED) {
            return false;
        }
        OrganizationMember member = organizationMemberMapper.findEnabledByUserIdAndOrgId(userId, orgId);
        if (member == null) {
            return false;
        }
        return hasAnyPermission(orgId, member, List.of(code));
    }

    public List<String> resolveEffectivePermissions(Long orgId, OrganizationMember member) {
        if (orgId == null || member == null) {
            return List.of();
        }
        if (isOwner(member)) {
            return orgPermissionMapper.listEnabledCodes();
        }
        return orgMemberRoleMapper.selectEnabledPermissionCodesByMemberId(orgId, member.getId());
    }

    public List<Long> listEnabledMemberUserIdsWithPermission(Long orgId, String code) {
        if (orgId == null || code == null || code.isBlank()) {
            return List.of();
        }
        if (!orgPermissionMapper.existsEnabledByCodes(List.of(code))) {
            return List.of();
        }
        Set<Long> userIds = new TreeSet<>(organizationMemberMapper.listEnabledOwnerUserIds(orgId));
        userIds.addAll(orgMemberRoleMapper.selectEnabledMemberUserIdsByPermissionCode(orgId, code));
        return List.copyOf(userIds);
    }

    public boolean hasAnyAssignedRole(Long orgId, Long memberId) {
        if (orgId == null || memberId == null) {
            return false;
        }
        return orgMemberRoleMapper.countActiveRolesForMember(orgId, memberId) > 0;
    }

    public Map<Long, List<OrgRoleBriefBO>> listMemberRolesMap(Long orgId, Collection<Long> memberIds) {
        if (orgId == null || memberIds == null || memberIds.isEmpty()) {
            return Map.of();
        }
        List<OrgMemberRole> bindings = orgMemberRoleMapper.listByMemberIds(memberIds);
        if (bindings.isEmpty()) {
            return Map.of();
        }
        Set<Long> roleIds = bindings.stream()
                .filter(b -> orgId.equals(b.getOrgId()))
                .map(OrgMemberRole::getRoleId)
                .collect(Collectors.toSet());
        if (roleIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, OrgRole> roleMap = orgRoleMapper.listByOrgIdAndIds(orgId, roleIds).stream()
                .collect(Collectors.toMap(OrgRole::getId, Function.identity()));
        return bindings.stream()
                .filter(b -> orgId.equals(b.getOrgId()))
                .collect(Collectors.groupingBy(
                        OrgMemberRole::getMemberId,
                        Collectors.mapping(
                                b -> roleMap.get(b.getRoleId()),
                                Collectors.filtering(Objects::nonNull, Collectors.collectingAndThen(
                                        Collectors.toList(),
                                        list -> list.stream()
                                                .sorted(Comparator.comparing(OrgRole::getCreatedAt, Comparator.nullsLast(LocalDateTime::compareTo))
                                                        .thenComparing(OrgRole::getId))
                                                .map(r -> new OrgRoleBriefBO(r.getId(), r.getName()))
                                                .toList())))));
    }

    @Transactional(rollbackFor = Exception.class)
    public List<OrgRoleBriefBO> assignMemberRoles(Long orgId, Long memberId, List<Long> rawRoleIds) {
        OrganizationMember member = organizationMemberMapper.selectById(memberId);
        if (member == null || !orgId.equals(member.getOrgId())) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "成员不存在");
        }
        if (isOwner(member)) {
            throw new AppException(ResultCode.OPERATION_FAIL, "不可修改组织所有者的角色");
        }
        List<Long> distinctRoleIds = rawRoleIds == null ? List.of() : new ArrayList<>(new LinkedHashSet<>(rawRoleIds));
        if (distinctRoleIds.stream().anyMatch(Objects::isNull)) {
            throw new AppException(ResultCode.PARAM_ERROR, "角色ID不能为空");
        }
        List<OrgRole> roles = orgRoleMapper.listByOrgIdAndIds(orgId, distinctRoleIds);
        if (roles.size() != distinctRoleIds.size()) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "存在无效的角色");
        }

        orgMemberRoleMapper.deleteByMemberId(memberId);
        LocalDateTime now = LocalDateTime.now(clock);
        for (OrgRole role : roles) {
            orgMemberRoleMapper.insert(OrgMemberRole.builder()
                    .orgId(orgId)
                    .memberId(memberId)
                    .roleId(role.getId())
                    .createdAt(now)
                    .build());
        }
        return roles.stream()
                .map(r -> new OrgRoleBriefBO(r.getId(), r.getName()))
                .toList();
    }
}
