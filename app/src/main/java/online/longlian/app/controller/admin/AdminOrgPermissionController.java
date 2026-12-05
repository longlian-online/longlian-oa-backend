package online.longlian.app.controller.admin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.annotation.ResponseMessage;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgPermissionCreateBO;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgPermissionQueryBO;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgPermissionResultBO;
import online.longlian.app.pojo.bo.rbac.RbacBOs.OrgPermissionUpdateBO;
import online.longlian.app.pojo.dto.admin.OrgPermissionCreateDTO;
import online.longlian.app.pojo.dto.admin.OrgPermissionUpdateDTO;
import online.longlian.app.pojo.dto.common.ChangeStatusDTO;
import online.longlian.app.pojo.vo.common.OrgPermissionVO;
import online.longlian.app.service.rbac.OrgPermissionService;
import online.longlian.common.enumeration.Status;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "系统管理-组织权限目录", description = "维护组织管理端权限定义")
@RestController
@RequestMapping("/admin/org-permissions")
@RequiredArgsConstructor
public class AdminOrgPermissionController {

    private final OrgPermissionService orgPermissionService;

    @Operation(summary = "查询组织权限目录")
    @GetMapping({"", "/"})
    @ResponseMessage("查询成功")
    public List<OrgPermissionVO> list(@RequestParam(required = false) String keyword,
                                      @RequestParam(required = false) String groupName,
                                      @RequestParam(required = false) Status status) {
        return orgPermissionService.listForAdmin(new OrgPermissionQueryBO(keyword, groupName, status)).stream()
                .map(AdminOrgPermissionController::toVO)
                .toList();
    }

    @Operation(summary = "新增组织权限定义")
    @PostMapping({"", "/"})
    @ResponseMessage("创建成功")
    public OrgPermissionVO create(@RequestBody @Valid OrgPermissionCreateDTO dto) {
        OrgPermissionResultBO result = orgPermissionService.create(new OrgPermissionCreateBO(
                dto.getCode(), dto.getName(), dto.getGroupName(), dto.getDescription(), dto.getSortOrder()));
        return toVO(result);
    }

    @Operation(summary = "编辑组织权限元数据（不可修改编码）")
    @PutMapping("/{id}")
    @ResponseMessage("更新成功")
    public OrgPermissionVO update(@PathVariable Long id,
                                  @RequestBody @Valid OrgPermissionUpdateDTO dto) {
        OrgPermissionResultBO result = orgPermissionService.update(new OrgPermissionUpdateBO(
                id, dto.getName(), dto.getGroupName(), dto.getDescription(), dto.getSortOrder()));
        return toVO(result);
    }

    @Operation(summary = "启用或停用组织权限")
    @PatchMapping("/{id}/status")
    @ResponseMessage("状态修改成功")
    public void updateStatus(@PathVariable Long id,
                             @RequestBody @Valid ChangeStatusDTO dto) {
        orgPermissionService.updateStatus(id, dto.getStatus());
    }

    @Operation(summary = "删除组织权限（未被任何组织角色引用时可删）")
    @DeleteMapping("/{id}")
    @ResponseMessage("删除成功")
    public void delete(@PathVariable Long id) {
        orgPermissionService.delete(id);
    }

    private static OrgPermissionVO toVO(OrgPermissionResultBO bo) {
        return OrgPermissionVO.builder()
                .id(bo.id())
                .code(bo.code())
                .name(bo.name())
                .groupName(bo.groupName())
                .description(bo.description())
                .sortOrder(bo.sortOrder())
                .status(bo.status())
                .usedRoleCount(bo.usedRoleCount())
                .createdAt(bo.createdAt())
                .updatedAt(bo.updatedAt())
                .build();
    }
}
