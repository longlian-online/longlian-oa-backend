package online.longlian.app.controller.orgadmin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.annotation.RequireOrgPermission;
import online.longlian.app.common.annotation.ResponseMessage;
import online.longlian.app.common.annotation.UserSession;
import online.longlian.app.common.enumeration.OrgPermission;
import online.longlian.app.common.enumeration.OrganizationDeclaration;
import online.longlian.app.common.resolver.SessionContext;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteCreateParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteDeleteParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteGroupCreateParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteGroupDeleteParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteGroupUpdateParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteListParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteResultBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteStatusParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteUpdateParamsBO;
import online.longlian.app.pojo.dto.common.ChangeStatusDTO;
import online.longlian.app.pojo.dto.orgadmin.OrganizationSiteGroupSaveDTO;
import online.longlian.app.pojo.dto.orgadmin.OrganizationSiteListDTO;
import online.longlian.app.pojo.dto.orgadmin.OrganizationSiteSaveDTO;
import online.longlian.app.pojo.dto.orgadmin.OrganizationSiteSettingsDTO;
import online.longlian.app.pojo.vo.common.PageResultVO;
import online.longlian.app.pojo.vo.orgadmin.OrganizationSiteAdminVO;
import online.longlian.app.pojo.vo.orgadmin.OrganizationSiteGroupVO;
import online.longlian.app.pojo.vo.orgadmin.OrganizationSiteSettingsVO;
import online.longlian.app.service.organization.site.OrganizationSiteService;
import org.springframework.beans.BeanUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "组织站点导航管理", description = "组织站点导航分组、条目、权重与启停配置")
@RequestMapping("/orgadmin/sites")
@RestController("orgAdminOrganizationSiteController")
@RequiredArgsConstructor
@RequireOrgPermission(OrgPermission.SITES)
public class OrganizationSiteController {

    private final OrganizationSiteService organizationSiteService;

    @Operation(summary = "分页查询组织站点导航列表")
    @GetMapping("")
    @ResponseMessage("查询成功")
    public PageResultVO<OrganizationSiteAdminVO> listSites(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @ModelAttribute @Valid OrganizationSiteListDTO listDTO) {
        PageResultBO<OrganizationSiteResultBO> resultBO = organizationSiteService.listAdminSites(
                OrganizationSiteListParamsBO.builder()
                        .orgId(sessionContext.orgId())
                        .keyword(listDTO.getKeyword())
                        .page(new PageParamsBO(listDTO.getPageNum(), listDTO.getPageSize()))
                        .build());
        List<OrganizationSiteAdminVO> list = resultBO.getList().stream()
                .map(bo -> {
                    OrganizationSiteAdminVO vo = new OrganizationSiteAdminVO();
                    BeanUtils.copyProperties(bo, vo);
                    return vo;
                })
                .toList();
        return new PageResultVO<>(list, resultBO.getTotal());
    }

    @Operation(summary = "查询当前组织站点分组列表（按分组权重降序、ID 升序）")
    @GetMapping("/groups")
    @ResponseMessage("查询成功")
    public List<OrganizationSiteGroupVO> listSiteGroups(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext) {
        return organizationSiteService.listSiteGroups(sessionContext.orgId()).stream()
                .map(bo -> {
                    OrganizationSiteGroupVO vo = new OrganizationSiteGroupVO();
                    BeanUtils.copyProperties(bo, vo);
                    return vo;
                })
                .toList();
    }

    @Operation(summary = "新增组织站点分组")
    @PostMapping("/groups")
    @ResponseMessage("创建成功")
    public void createSiteGroup(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @RequestBody @Valid OrganizationSiteGroupSaveDTO saveDTO) {
        organizationSiteService.createSiteGroup(OrganizationSiteGroupCreateParamsBO.builder()
                .orgId(sessionContext.orgId())
                .creatorId(sessionContext.userId())
                .name(saveDTO.getName())
                .priority(saveDTO.getPriority())
                .build());
    }

    @Operation(summary = "编辑组织站点分组")
    @PutMapping("/groups/{groupId}")
    @ResponseMessage("修改成功")
    public void updateSiteGroup(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long groupId,
            @RequestBody @Valid OrganizationSiteGroupSaveDTO saveDTO) {
        organizationSiteService.updateSiteGroup(OrganizationSiteGroupUpdateParamsBO.builder()
                .groupId(groupId)
                .orgId(sessionContext.orgId())
                .name(saveDTO.getName())
                .priority(saveDTO.getPriority())
                .build());
    }

    @Operation(summary = "删除组织站点分组（组内站点自动转为未分组）")
    @DeleteMapping("/groups/{groupId}")
    @ResponseMessage("删除成功")
    public void deleteSiteGroup(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long groupId) {
        organizationSiteService.deleteSiteGroup(OrganizationSiteGroupDeleteParamsBO.builder()
                .groupId(groupId)
                .orgId(sessionContext.orgId())
                .build());
    }

    @Operation(summary = "查询当前组织站点导航展示开关")
    @GetMapping("/settings")
    @ResponseMessage("查询成功")
    public OrganizationSiteSettingsVO getSiteSettings(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext) {
        return new OrganizationSiteSettingsVO(
                organizationSiteService.isSiteNavigationEnabled(sessionContext.orgId()));
    }

    @Operation(summary = "更新当前组织站点导航展示开关")
    @PutMapping("/settings")
    @ResponseMessage("设置已更新")
    public void updateSiteSettings(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @RequestBody @Valid OrganizationSiteSettingsDTO settingsDTO) {
        organizationSiteService.updateSiteNavigationEnabled(
                sessionContext.orgId(), Boolean.TRUE.equals(settingsDTO.getEnabled()));
    }

    @Operation(summary = "新增组织站点")
    @PostMapping("")
    @ResponseMessage("创建成功")
    public void createSite(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @RequestBody @Valid OrganizationSiteSaveDTO saveDTO) {
        organizationSiteService.createSite(OrganizationSiteCreateParamsBO.builder()
                .orgId(sessionContext.orgId())
                .creatorId(sessionContext.userId())
                .groupId(saveDTO.getGroupId())
                .name(saveDTO.getName())
                .url(saveDTO.getUrl())
                .icon(saveDTO.getIcon())
                .iconFileId(saveDTO.getIconFileId())
                .description(saveDTO.getDescription())
                .priority(saveDTO.getPriority())
                .build());
    }

    @Operation(summary = "编辑组织站点")
    @PutMapping("/{siteId}")
    @ResponseMessage("修改成功")
    public void updateSite(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long siteId,
            @RequestBody @Valid OrganizationSiteSaveDTO saveDTO) {
        organizationSiteService.updateSite(OrganizationSiteUpdateParamsBO.builder()
                .siteId(siteId)
                .orgId(sessionContext.orgId())
                .operatorId(sessionContext.userId())
                .groupId(saveDTO.getGroupId())
                .name(saveDTO.getName())
                .url(saveDTO.getUrl())
                .icon(saveDTO.getIcon())
                .iconFileId(saveDTO.getIconFileId())
                .description(saveDTO.getDescription())
                .priority(saveDTO.getPriority())
                .build());
    }

    @Operation(summary = "启用或停用组织站点")
    @PutMapping("/{siteId}/status")
    @ResponseMessage("状态更新成功")
    public void changeSiteStatus(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long siteId,
            @RequestBody @Valid ChangeStatusDTO statusDTO) {
        organizationSiteService.changeSiteStatus(OrganizationSiteStatusParamsBO.builder()
                .siteId(siteId)
                .orgId(sessionContext.orgId())
                .status(statusDTO.getStatus())
                .build());
    }

    @Operation(summary = "删除组织站点")
    @DeleteMapping("/{siteId}")
    @ResponseMessage("删除成功")
    public void deleteSite(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long siteId) {
        organizationSiteService.deleteSite(OrganizationSiteDeleteParamsBO.builder()
                .siteId(siteId)
                .orgId(sessionContext.orgId())
                .build());
    }
}
