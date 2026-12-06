package online.longlian.app.controller.orgadmin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import online.longlian.app.common.annotation.ResponseMessage;
import online.longlian.app.common.annotation.UserSession;
import online.longlian.app.common.enumeration.OrganizationDeclaration;
import online.longlian.app.common.resolver.SessionContext;
import online.longlian.app.pojo.bo.organization.OrgAdminGetOrganizationInfoResultBO;
import online.longlian.app.pojo.bo.organization.OrgAdminUpdateOrganizationInfoParamsBO;
import online.longlian.app.pojo.dto.orgadmin.OrgAdminUpdateOrganizationInfoDTO;
import online.longlian.app.pojo.vo.orgadmin.OrgAdminOrganizationInfoVO;
import online.longlian.app.service.organization.profile.OrgAdminOrganizationService;
import online.longlian.app.common.annotation.RequireOrgPermission;
import online.longlian.app.common.enumeration.OrgPermission;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@Tag(name = "组织信息管理接口", description = "组织相关接口")
@RequestMapping("/orgadmin/organizations")
@RestController
@RequiredArgsConstructor
@RequireOrgPermission(OrgPermission.SETTINGS)
public class OrgAdminOrganizationController {

    private final OrgAdminOrganizationService orgAdminOrganizationService;

    @Operation(summary = "获取组织信息", description = "获取组织管理员所在组织的头像、组名和简介")
    @GetMapping("")
    @ResponseMessage("查询成功")
    public OrgAdminOrganizationInfoVO getOrganizationInfo(@UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext) {
        OrgAdminGetOrganizationInfoResultBO resultBO = orgAdminOrganizationService.getOrganizationInfo(
                sessionContext.orgId());

        return OrgAdminOrganizationInfoVO.builder()
                .id(resultBO.getId())
                .name(resultBO.getName())
                .avatarUrl(resultBO.getAvatarUrl())
                .avatarFileId(resultBO.getAvatarFileId())
                .description(resultBO.getDescription())
                .build();
    }

    @Operation(summary = "更新组织信息", description = "更新组织的头像、组名和简介")
    @PutMapping("")
    @ResponseMessage("更新成功")
    public void updateOrganizationInfo(@UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
                                        @RequestBody @Valid OrgAdminUpdateOrganizationInfoDTO updateOrganizationInfoDTO) {
        orgAdminOrganizationService.updateOrganizationInfo(
                OrgAdminUpdateOrganizationInfoParamsBO.builder()
                        .orgId(sessionContext.orgId())
                        .userId(sessionContext.userId())
                        .name(updateOrganizationInfoDTO.getName())
                        .avatarFileId(updateOrganizationInfoDTO.getAvatarFileId())
                        .description(updateOrganizationInfoDTO.getDescription())
                        .build()
        );
    }
}
