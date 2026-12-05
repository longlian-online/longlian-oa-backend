package online.longlian.app.service.rbac;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.OrgMemberRoleMapper;
import online.longlian.app.mapper.OrgPermissionMapper;
import online.longlian.app.mapper.OrgRoleMapper;
import online.longlian.app.mapper.OrgRolePermissionMapper;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgPermissionResultBO;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgRoleResultBO;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgRoleSaveBO;
import online.longlian.app.pojo.entity.OrgPermission;
import online.longlian.app.pojo.entity.OrgRole;
import online.longlian.app.pojo.entity.OrgRolePermission;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class OrgRoleService {

    public static final String DEFAULT_ADMIN_ROLE_NAME = "组织管理员";
    private static final String DEFAULT_ADMIN_ROLE_DESCRIPTION = "默认组织管理员角色，拥有全部组织管理权限";

    private final OrgRoleMapper orgRoleMapper;
    private final OrgPermissionMapper orgPermissionMapper;
    private final OrgRolePermissionMapper orgRolePermissionMapper;
    private final OrgMemberRoleMapper orgMemberRoleMapper;
    private final Clock clock;

    public List<OrgRoleResultBO> listRoles(Long orgId) {
        List<OrgRole> roles = orgRoleMapper.listByOrgId(orgId);
        if (roles.isEmpty()) {
            return List.of();
        }
        List<Long> roleIds = roles.stream().map(OrgRole::getId).toList();
        List<OrgRolePermission> bindings = orgRolePermissionMapper.listByRoleIds(roleIds);
        Set<Long> permissionIds = bindings.stream()
                .map(OrgRolePermission::getPermissionId)
                .collect(Collectors.toSet());
        Map<Long, OrgPermission> permissionMap = permissionIds.isEmpty()
                ? Map.of()
                : orgPermissionMapper.selectBatchIds(permissionIds).stream()
                .collect(Collectors.toMap(OrgPermission::getId, Function.identity()));
        Map<Long, List<OrgPermissionResultBO>> rolePermissionsMap = bindings.stream()
                .collect(Collectors.groupingBy(
                        OrgRolePermission::getRoleId,
                        Collectors.mapping(
                                b -> permissionMap.get(b.getPermissionId()),
                                Collectors.filtering(Objects::nonNull, Collectors.collectingAndThen(
                                        Collectors.toList(),
                                        list -> list.stream()
                                                .sorted(Comparator.comparing(OrgPermission::getSortOrder, Comparator.nullsLast(Integer::compareTo))
                                                        .thenComparing(OrgPermission::getId))
                                                .map(p -> OrgPermissionService.toResult(p, null))
                                                .toList())))));
        Map<Long, Long> memberCountMap = orgMemberRoleMapper.countActiveMembersByRoleIds(orgId, roleIds).stream()
                .collect(Collectors.toMap(
                        OrgMemberRoleMapper.RoleMemberCount::roleId,
                        OrgMemberRoleMapper.RoleMemberCount::memberCount));

        return roles.stream()
                .map(role -> new OrgRoleResultBO(
                        role.getId(),
                        role.getName(),
                        role.getDescription(),
                        rolePermissionsMap.getOrDefault(role.getId(), List.of()),
                        memberCountMap.getOrDefault(role.getId(), 0L),
                        role.getCreatedAt(),
                        role.getUpdatedAt()))
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public OrgRoleResultBO createRole(OrgRoleSaveBO params) {
        String name = normalizeRoleName(params.name());
        String description = normalizeDescription(params.description());
        if (orgRoleMapper.findByOrgIdAndName(params.orgId(), name) != null) {
            throw new AppException(ResultCode.OPERATION_FAIL, "角色名称已存在");
        }
        List<OrgPermission> permissions = resolveValidEnabledPermissions(params.permissionIds());

        LocalDateTime now = LocalDateTime.now(clock);
        OrgRole role = OrgRole.builder()
                .orgId(params.orgId())
                .name(name)
                .description(description)
                .createdAt(now)
                .updatedAt(now)
                .build();
        orgRoleMapper.insert(role);
        replaceRolePermissions(params.orgId(), role.getId(), permissions, now);

        return new OrgRoleResultBO(
                role.getId(),
                role.getName(),
                role.getDescription(),
                permissions.stream().map(p -> OrgPermissionService.toResult(p, null)).toList(),
                0L,
                role.getCreatedAt(),
                role.getUpdatedAt());
    }

    @Transactional(rollbackFor = Exception.class)
    public OrgRoleResultBO updateRole(OrgRoleSaveBO params) {
        OrgRole existing = orgRoleMapper.findByOrgIdAndId(params.orgId(), params.roleId());
        if (existing == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "角色不存在");
        }
        String name = normalizeRoleName(params.name());
        String description = normalizeDescription(params.description());
        OrgRole duplicate = orgRoleMapper.findByOrgIdAndName(params.orgId(), name);
        if (duplicate != null && !duplicate.getId().equals(existing.getId())) {
            throw new AppException(ResultCode.OPERATION_FAIL, "角色名称已存在");
        }
        List<OrgPermission> permissions = resolveValidEnabledPermissions(params.permissionIds());

        LocalDateTime now = LocalDateTime.now(clock);
        existing.setName(name);
        existing.setDescription(description);
        existing.setUpdatedAt(now);
        orgRoleMapper.updateById(existing);
        replaceRolePermissions(params.orgId(), existing.getId(), permissions, now);

        Map<Long, Long> memberCountMap = orgMemberRoleMapper
                .countActiveMembersByRoleIds(params.orgId(), List.of(existing.getId())).stream()
                .collect(Collectors.toMap(
                        OrgMemberRoleMapper.RoleMemberCount::roleId,
                        OrgMemberRoleMapper.RoleMemberCount::memberCount));
        return new OrgRoleResultBO(
                existing.getId(),
                existing.getName(),
                existing.getDescription(),
                permissions.stream().map(p -> OrgPermissionService.toResult(p, null)).toList(),
                memberCountMap.getOrDefault(existing.getId(), 0L),
                existing.getCreatedAt(),
                existing.getUpdatedAt());
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteRole(Long orgId, Long roleId) {
        OrgRole existing = orgRoleMapper.findByOrgIdAndId(orgId, roleId);
        if (existing == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "角色不存在");
        }
        orgMemberRoleMapper.deleteByRoleId(roleId);
        orgRolePermissionMapper.deleteByRoleId(roleId);
        orgRoleMapper.deleteById(roleId);
    }

    /**
     * 新建组织时自动创建默认「组织管理员」角色并绑定当前全部已启用权限。
     */
    @Transactional(rollbackFor = Exception.class)
    public OrgRole initializeDefaultAdminRole(Long orgId) {
        OrgRole existing = orgRoleMapper.findByOrgIdAndName(orgId, DEFAULT_ADMIN_ROLE_NAME);
        if (existing != null) {
            return existing;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        OrgRole role = OrgRole.builder()
                .orgId(orgId)
                .name(DEFAULT_ADMIN_ROLE_NAME)
                .description(DEFAULT_ADMIN_ROLE_DESCRIPTION)
                .createdAt(now)
                .updatedAt(now)
                .build();
        orgRoleMapper.insert(role);

        List<OrgPermission> enabledPermissions = orgPermissionMapper.listEnabledOrdered();
        replaceRolePermissions(orgId, role.getId(), enabledPermissions, now);
        return role;
    }

    private List<OrgPermission> resolveValidEnabledPermissions(List<Long> rawIds) {
        if (rawIds == null || rawIds.isEmpty()) {
            return List.of();
        }
        List<Long> distinctIds = new ArrayList<>(new LinkedHashSet<>(rawIds));
        if (distinctIds.stream().anyMatch(Objects::isNull)) {
            throw new AppException(ResultCode.PARAM_ERROR, "权限ID不能为空");
        }
        List<OrgPermission> found = orgPermissionMapper.listEnabledByIds(distinctIds);
        if (found.size() != distinctIds.size()) {
            throw new AppException(ResultCode.OPERATION_FAIL, "存在无效或已停用的权限");
        }
        return found;
    }

    private void replaceRolePermissions(Long orgId, Long roleId, List<OrgPermission> permissions, LocalDateTime now) {
        orgRolePermissionMapper.deleteByRoleId(roleId);
        for (OrgPermission permission : permissions) {
            orgRolePermissionMapper.insert(OrgRolePermission.builder()
                    .orgId(orgId)
                    .roleId(roleId)
                    .permissionId(permission.getId())
                    .createdAt(now)
                    .build());
        }
    }

    private String normalizeRoleName(String raw) {
        if (!StringUtils.hasText(raw)) {
            throw new AppException(ResultCode.PARAM_ERROR, "角色名称不能为空");
        }
        String trimmed = raw.trim();
        if (trimmed.length() > 32) {
            throw new AppException(ResultCode.PARAM_ERROR, "角色名称长度不能超过32个字符");
        }
        return trimmed;
    }

    private String normalizeDescription(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.length() > 200) {
            throw new AppException(ResultCode.PARAM_ERROR, "角色说明长度不能超过200个字符");
        }
        return trimmed;
    }
}
