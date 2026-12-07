package online.longlian.app.controller.app;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.annotation.ResponseMessage;
import online.longlian.app.common.annotation.UserSession;
import online.longlian.app.common.enumeration.OrganizationDeclaration;
import online.longlian.app.common.resolver.SessionContext;
import online.longlian.app.pojo.vo.app.OrganizationSiteVO;
import online.longlian.app.service.organization.site.OrganizationSiteService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "站点导航", description = "当前组织在广场展示的外部关联站点")
@RequestMapping("/app/sites")
@RestController("appOrganizationSiteController")
@RequiredArgsConstructor
public class OrganizationSiteController {

    private final OrganizationSiteService organizationSiteService;

    @Operation(
            summary = "查询当前组织启用中的关联站点",
            description = "有分组优先、按分组权重降序与分组ID升序，组内（及未分组「其他」）按站点权重降序与站点ID升序返回")
    @GetMapping("")
    @ResponseMessage("查询成功")
    public List<OrganizationSiteVO> listSites(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext) {
        return organizationSiteService.listEnabledSites(sessionContext.orgId()).stream()
                .map(bo -> OrganizationSiteVO.builder()
                        .id(bo.getId())
                        .groupId(bo.getGroupId())
                        .groupName(bo.getGroupName())
                        .groupPriority(bo.getGroupPriority())
                        .name(bo.getName())
                        .url(bo.getUrl())
                        .icon(bo.getIcon())
                        .iconFileId(bo.getIconFileId())
                        .iconUrl(bo.getIconUrl())
                        .description(bo.getDescription())
                        .priority(bo.getPriority())
                        .build())
                .toList();
    }
}
