package online.longlian.app.controller.admin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import online.longlian.app.common.annotation.RequireAdminRole;
import online.longlian.app.common.annotation.ResponseMessage;
import online.longlian.app.common.enumeration.AdminRolePolicy;
import online.longlian.app.common.security.CurrentUserContext;
import online.longlian.app.pojo.bo.admin.*;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.dto.admin.OrgListDTO;
import online.longlian.app.pojo.dto.admin.GenerateInviteCodeDTO;
import online.longlian.app.pojo.dto.common.ChangeStatusDTO;
import online.longlian.app.pojo.vo.admin.OrgDetailInfoVO;
import online.longlian.app.pojo.vo.common.PageResultVO;
import online.longlian.app.pojo.vo.common.InviteCodeVO;
import online.longlian.app.service.admin.organization.OrganizationService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@Tag(name = "组织接口", description = "组织相关接口")
@RequestMapping("/admin/organizations")
@RestController
@RequireAdminRole(AdminRolePolicy.ANY_ADMIN)
@RequiredArgsConstructor
public class AdminOrganizationController {

    private final OrganizationService organizationService;
    private final CurrentUserContext currentUserContext;

    @Operation(summary = "分页查询组织列表")
    @GetMapping("/")
    @ResponseMessage("ok")
    public PageResultVO<OrgDetailInfoVO> getOrgListInfo(@Valid OrgListDTO dto) {
        AdminOrganizationListParamsBO bo = new AdminOrganizationListParamsBO(
                dto.getOrgName(),
                dto.getStartCreateTime(),
                dto.getEndCreateTime(),
                new PageParamsBO(dto.getPageNum(), dto.getPageSize())
        );

        PageResultBO<AdminOrganizationListResultBO> organizationPage = organizationService.getOrgListInfo(bo);

        List<OrgDetailInfoVO> list = organizationPage
                .getList()
                .stream()
                .map(org -> new OrgDetailInfoVO(
                        org.getId(),
                        org.getName(),
                        org.getAvatarUrl(),
                        org.getStatus(),
                        org.getCreatedAt())
                )
                .toList();

        return new PageResultVO<>(list, organizationPage.getTotal());
    }

    @Operation(
            summary = "生成邀请码（超管）",
            description = "生成一次性邀请码，到期时间由邀请人指定；供超管邀请新用户注册并创建组织使用"
    )
    @RequireAdminRole(AdminRolePolicy.ROOT_ONLY)
    @PostMapping("/invite-codes/create-org")
    @ResponseMessage("生成成功")
    public InviteCodeVO generateCreateOrgInviteCode(@RequestBody @Valid GenerateInviteCodeDTO dto) {
        AdminGenerateInviteCodeResultBO resultBO = organizationService.generateCreateOrgInviteCode(
                new AdminGenerateCreateOrgInviteCodeParamsBO(currentUserContext.getAdminId(), dto.getExpiredAt())
        );
        return InviteCodeVO.builder()
                .inviteCode(resultBO.getInviteCode())
                .expireAt(resultBO.getExpireAt())
                .build();
    }

    @Operation(summary = "操作组织状态", description = "启用或禁用指定组织。status: ENABLED-启用，DISABLED-禁用")
    @RequireAdminRole(AdminRolePolicy.ROOT_ONLY)
    @PatchMapping("/{orgId}/status")
    @ResponseMessage("ok")
    public void changeOrgStatus(@PathVariable Long orgId, @RequestBody @Valid ChangeStatusDTO dto) {
        AdminOrganizationUpdateStatusParamsBO bo = new AdminOrganizationUpdateStatusParamsBO(orgId, dto.getStatus(), currentUserContext.getAdminId());
        organizationService.updateOrgStatus(bo);
    }
}
