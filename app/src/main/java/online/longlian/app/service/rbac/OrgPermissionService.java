package online.longlian.app.service.rbac;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.OrgPermissionMapper;
import online.longlian.app.mapper.OrgRolePermissionMapper;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgPermissionCreateBO;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgPermissionQueryBO;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgPermissionResultBO;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgPermissionUpdateBO;
import online.longlian.app.pojo.entity.OrgPermission;
import online.longlian.common.enumeration.Status;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class OrgPermissionService {

    private static final Pattern CODE_PATTERN = Pattern.compile("^[a-z][a-z0-9:_-]{1,63}$");

    private final OrgPermissionMapper orgPermissionMapper;
    private final OrgRolePermissionMapper orgRolePermissionMapper;
    private final Clock clock;

    public List<OrgPermissionResultBO> listForAdmin(OrgPermissionQueryBO query) {
        List<OrgPermission> permissions = orgPermissionMapper.listOrdered(
                query.keyword(), query.groupName(), query.status());
        if (permissions.isEmpty()) {
            return List.of();
        }
        List<Long> ids = permissions.stream().map(OrgPermission::getId).toList();
        Map<Long, Long> usageMap = orgRolePermissionMapper.countActiveRolesByPermissionIds(ids).stream()
                .collect(Collectors.toMap(
                        OrgRolePermissionMapper.PermissionUsageCount::permissionId,
                        OrgRolePermissionMapper.PermissionUsageCount::roleCount));
        return permissions.stream()
                .map(p -> toResult(p, usageMap.getOrDefault(p.getId(), 0L)))
                .toList();
    }

    public List<OrgPermissionResultBO> listEnabledForOrgAdmin() {
        return orgPermissionMapper.listEnabledOrdered().stream()
                .map(p -> toResult(p, null))
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public OrgPermissionResultBO create(OrgPermissionCreateBO params) {
        String code = normalizeCode(params.code());
        String name = normalizeRequiredText(params.name(), "权限名称", 50);
        String groupName = normalizeRequiredText(params.groupName(), "权限分组", 32);
        String description = normalizeOptionalText(params.description(), "权限说明", 200);
        int sortOrder = params.sortOrder() == null ? 0 : params.sortOrder();

        if (orgPermissionMapper.findByCode(code) != null) {
            throw new AppException(ResultCode.OPERATION_FAIL, "权限编码已存在");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        OrgPermission entity = OrgPermission.builder()
                .code(code)
                .name(name)
                .groupName(groupName)
                .description(description)
                .sortOrder(sortOrder)
                .status(Status.ENABLED)
                .createdAt(now)
                .updatedAt(now)
                .build();
        try {
            orgPermissionMapper.insert(entity);
        } catch (DuplicateKeyException e) {
            throw new AppException(ResultCode.OPERATION_FAIL, "权限编码已存在");
        }
        return toResult(entity, 0L);
    }

    @Transactional(rollbackFor = Exception.class)
    public OrgPermissionResultBO update(OrgPermissionUpdateBO params) {
        OrgPermission existing = requireExisting(params.id());
        String name = normalizeRequiredText(params.name(), "权限名称", 50);
        String groupName = normalizeRequiredText(params.groupName(), "权限分组", 32);
        String description = normalizeOptionalText(params.description(), "权限说明", 200);
        int sortOrder = params.sortOrder() == null ? existing.getSortOrder() : params.sortOrder();

        existing.setName(name);
        existing.setGroupName(groupName);
        existing.setDescription(description);
        existing.setSortOrder(sortOrder);
        existing.setUpdatedAt(LocalDateTime.now(clock));
        orgPermissionMapper.updateById(existing);

        long usedRoleCount = orgRolePermissionMapper.countActiveRolesByPermissionId(existing.getId());
        return toResult(existing, usedRoleCount);
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(Long id, Status status) {
        if (status == null) {
            throw new AppException(ResultCode.PARAM_ERROR, "状态不能为空");
        }
        OrgPermission existing = requireExisting(id);
        if (existing.getStatus() == status) {
            return;
        }
        existing.setStatus(status);
        existing.setUpdatedAt(LocalDateTime.now(clock));
        orgPermissionMapper.updateById(existing);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        OrgPermission existing = requireExisting(id);
        long usedRoleCount = orgRolePermissionMapper.countActiveRolesByPermissionId(existing.getId());
        if (usedRoleCount > 0) {
            throw new AppException(ResultCode.OPERATION_FAIL, "权限已被组织角色引用，无法删除，请改为停用");
        }
        orgPermissionMapper.deleteById(existing.getId());
    }

    private OrgPermission requireExisting(Long id) {
        OrgPermission permission = orgPermissionMapper.selectById(id);
        if (permission == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "权限不存在");
        }
        return permission;
    }

    private String normalizeCode(String raw) {
        if (!StringUtils.hasText(raw)) {
            throw new AppException(ResultCode.PARAM_ERROR, "权限编码不能为空");
        }
        String trimmed = raw.trim();
        if (!CODE_PATTERN.matcher(trimmed).matches()) {
            throw new AppException(ResultCode.PARAM_ERROR, "权限编码格式不合法，仅允许小写字母开头及小写字母、数字、冒号、下划线、短横线（2-64位）");
        }
        return trimmed;
    }

    private String normalizeRequiredText(String raw, String fieldLabel, int maxLength) {
        if (!StringUtils.hasText(raw)) {
            throw new AppException(ResultCode.PARAM_ERROR, fieldLabel + "不能为空");
        }
        String trimmed = raw.trim();
        if (trimmed.length() > maxLength) {
            throw new AppException(ResultCode.PARAM_ERROR, fieldLabel + "长度不能超过" + maxLength + "个字符");
        }
        return trimmed;
    }

    private String normalizeOptionalText(String raw, String fieldLabel, int maxLength) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.length() > maxLength) {
            throw new AppException(ResultCode.PARAM_ERROR, fieldLabel + "长度不能超过" + maxLength + "个字符");
        }
        return trimmed;
    }

    static OrgPermissionResultBO toResult(OrgPermission entity, Long usedRoleCount) {
        return new OrgPermissionResultBO(
                entity.getId(),
                entity.getCode(),
                entity.getName(),
                entity.getGroupName(),
                entity.getDescription(),
                entity.getSortOrder(),
                entity.getStatus(),
                usedRoleCount,
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}
