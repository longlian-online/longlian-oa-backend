package online.longlian.app.pojo.bo.rbac;

import online.longlian.common.enumeration.Status;

import java.time.LocalDateTime;
import java.util.List;

public final class RbacBOs {

    private RbacBOs() {
    }

    public record OrgPermissionQueryBO(String keyword, String groupName, Status status) {
    }

    public record OrgPermissionCreateBO(String code, String name, String groupName, String description, Integer sortOrder) {
    }

    public record OrgPermissionUpdateBO(Long id, String name, String groupName, String description, Integer sortOrder) {
    }

    public record OrgPermissionResultBO(
            Long id,
            String code,
            String name,
            String groupName,
            String description,
            Integer sortOrder,
            Status status,
            Long usedRoleCount,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
    }

    public record OrgRoleBriefBO(Long id, String name) {
    }

    public record OrgRoleSaveBO(Long orgId, Long roleId, String name, String description, List<Long> permissionIds) {
    }

    public record OrgRoleResultBO(
            Long id,
            String name,
            String description,
            List<OrgPermissionResultBO> permissions,
            Long memberCount,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
    }
}
