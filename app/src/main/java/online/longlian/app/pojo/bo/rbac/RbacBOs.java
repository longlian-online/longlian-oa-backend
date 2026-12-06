package online.longlian.app.pojo.bo.rbac;

import java.time.LocalDateTime;
import java.util.List;

public final class RbacBOs {

    private RbacBOs() {
    }

    public record OrgPermissionItemBO(
            String code,
            String name,
            String groupName,
            String description) {
    }

    public record OrgRoleBriefBO(Long id, String name) {
    }

    public record OrgRoleSaveBO(Long orgId, Long roleId, String name, String description, List<String> permissionCodes) {
    }

    public record OrgRoleResultBO(
            Long id,
            String name,
            String description,
            List<OrgPermissionItemBO> permissions,
            Long memberCount,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
    }
}
