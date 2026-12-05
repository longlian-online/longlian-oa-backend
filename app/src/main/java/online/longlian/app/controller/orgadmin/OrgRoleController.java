package online.longlian.app.controller.orgadmin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.annotation.RequireOrgOwner;
import online.longlian.app.common.annotation.ResponseMessage;
import online.longlian.app.common.annotation.UserSession;
import online.longlian.app.common.enumeration.OrganizationDeclaration;
import online.longlian.app.common.resolver.SessionContext;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgPermissionResultBO;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgRoleResultBO;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgRoleSaveBO;
import online.longlian.app.pojo.dto.orgadmin.OrgRoleSaveDTO;
import online.longlian.app.pojo.vo.common.OrgPermissionVO;
import online.longlian.app.pojo.vo.orgadmin.OrgRoleVO;
import online.longlian.app.service.rbac.OrgPermissionService;
import online.longlian.app.service.rbac.OrgRoleService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "组织角色管理", description = "仅组织所有者可维护本组织的自定义角色与权限分配")
@RestController
@RequestMapping("/orgadmin/roles")
@RequiredArgsConstructor
@RequireOrgOwner
public class OrgRoleController {

    private final OrgRoleService orgRoleService;
    private final OrgPermissionService orgPermissionService;

    @Operation(summary = "获取当前可分配的已启用权限列表")
    @GetMapping("/permissions")
    @ResponseMessage("查询成功")
    public List<OrgPermissionVO> listAssignablePermissions(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext) {
        return orgPermissionService.listEnabledForOrgAdmin().stream()
                .map(OrgRoleController::toPermissionVO)
                .toList();
    }

    @Operation(summary = "获取本组织自定义角色列表")
    @GetMapping("")
    @ResponseMessage("查询成功")
    public List<OrgRoleVO> listRoles(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext) {
        return orgRoleService.listRoles(sessionContext.orgId()).stream()
                .map(OrgRoleController::toRoleVO)
                .toList();
    }

    @Operation(summary = "创建组织自定义角色")
    @PostMapping("")
    @ResponseMessage("创建成功")
    public OrgRoleVO createRole(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @RequestBody @Valid OrgRoleSaveDTO dto) {
        OrgRoleResultBO result = orgRoleService.createRole(new OrgRoleSaveBO(
                sessionContext.orgId(), null, dto.getName(), dto.getDescription(), dto.getPermissionIds()));
        return toRoleVO(result);
    }

    @Operation(summary = "更新组织自定义角色")
    @PutMapping("/{roleId}")
    @ResponseMessage("更新成功")
    public OrgRoleVO updateRole(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long roleId,
            @RequestBody @Valid OrgRoleSaveDTO dto) {
        OrgRoleResultBO result = orgRoleService.updateRole(new OrgRoleSaveBO(
                sessionContext.orgId(), roleId, dto.getName(), dto.getDescription(), dto.getPermissionIds()));
        return toRoleVO(result);
    }

    @Operation(summary = "删除组织自定义角色")
    @DeleteMapping("/{roleId}")
    @ResponseMessage("删除成功")
    public void deleteRole(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long roleId) {
        orgRoleService.deleteRole(sessionContext.orgId(), roleId);
    }

    private static OrgRoleVO toRoleVO(OrgRoleResultBO bo) {
        return OrgRoleVO.builder()
                .id(bo.id())
                .name(bo.name())
                .description(bo.description())
                .permissions(bo.permissions().stream().map(OrgRoleController::toPermissionVO).toList())
                .memberCount(bo.memberCount())
                .createdAt(bo.createdAt())
                .updatedAt(bo.updatedAt())
                .build();
    }

    private static OrgPermissionVO toPermissionVO(OrgPermissionResultBO bo) {
        return OrgPermissionVO.builder()
                .id(bo.id())
                .code(bo.code())
                .name(bo.name())
                .groupName(bo.groupName())
                .description(bo.description())
                .sortOrder(bo.sortOrder())
                .status(bo.status())
                .build();
    }
}
