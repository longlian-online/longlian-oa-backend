package online.longlian.app.service.rbac;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.constants.InviteConstants;
import online.longlian.app.common.enumeration.OrgPermission;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.security.OrganizationScope;
import online.longlian.app.common.security.RequestAccessContext;
import online.longlian.app.mapper.OrgMemberRoleMapper;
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

    private final OrgRoleMapper orgRoleMapper;
    private final OrgMemberRoleMapper orgMemberRoleMapper;
    private final OrganizationMapper organizationMapper;
    private final OrganizationMemberMapper organizationMemberMapper;
    private final Clock clock;

    public boolean isOwner(OrganizationMember member) {
        return member != null && InviteConstants.ROLE_ORG_OWNER.equals(member.getOrgRole());
    }

    public boolean hasAnyPermission(OrganizationScope scope, Collection<OrgPermission> permissions) {
        if (scope == null || permissions == null || permissions.isEmpty()) {
            return false;
        }
        if (scope.isOwner()) {
            return true;
        }
        Set<OrgPermission> effective = scope.resolvePermissions(() -> loadMemberPermissions(scope.orgId(), scope.memberId()));
        for (OrgPermission permission : permissions) {
            if (effective.contains(permission)) {
                return true;
            }
        }
        return false;
    }

    public boolean hasAnyPermission(Long orgId, OrganizationMember member, Collection<OrgPermission> permissions) {
        if (orgId == null || member == null || permissions == null || permissions.isEmpty()) {
            return false;
        }
        if (isOwner(member)) {
            return true;
        }
        List<String> codes = permissions.stream().map(OrgPermission::getCode).toList();
        return orgMemberRoleMapper.countMatchingEnabledPermissionsForMember(orgId, member.getId(), codes) > 0;
    }

    public boolean hasPermission(Long orgId, Long userId, OrgPermission permission) {
        if (orgId == null || orgId <= 0 || userId == null || permission == null) {
            return false;
        }
        if (RequestAccessContext.isOpenApi()) {
            return false;
        }
        OrganizationScope scope = RequestAccessContext.currentOrganizationScope();
        if (scope != null && scope.orgId() == orgId && scope.userId() == userId) {
            return hasAnyPermission(scope, List.of(permission));
        }
        Organization organization = organizationMapper.selectById(orgId);
        if (organization == null || organization.getStatus() != Status.ENABLED) {
            return false;
        }
        OrganizationMember member = organizationMemberMapper.findEnabledByUserIdAndOrgId(userId, orgId);
        if (member == null) {
            return false;
        }
        return hasAnyPermission(orgId, member, List.of(permission));
    }

    private Set<OrgPermission> loadMemberPermissions(Long orgId, Long memberId) {
        return orgMemberRoleMapper.selectEnabledPermissionCodesByMemberId(orgId, memberId).stream()
                .map(OrgPermission::findByCode)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    public List<String> resolveEffectivePermissions(Long orgId, OrganizationMember member) {
        if (orgId == null || member == null) {
            return List.of();
        }
        if (isOwner(member)) {
            return OrgPermission.allCodes();
        }
        return orgMemberRoleMapper.selectEnabledPermissionCodesByMemberId(orgId, member.getId()).stream()
                .map(OrgPermission::findByCode)
                .filter(Objects::nonNull)
                .sorted(Comparator.comparingInt(Enum::ordinal))
                .map(OrgPermission::getCode)
                .toList();
    }

    public List<Long> listEnabledMemberUserIdsWithPermission(Long orgId, OrgPermission permission) {
        if (orgId == null || permission == null) {
            return List.of();
        }
        Set<Long> userIds = new TreeSet<>(organizationMemberMapper.listEnabledOwnerUserIds(orgId));
        userIds.addAll(orgMemberRoleMapper.selectEnabledMemberUserIdsByPermissionCode(orgId, permission.getCode()));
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
