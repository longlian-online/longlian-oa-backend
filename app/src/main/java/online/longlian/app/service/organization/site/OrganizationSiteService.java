package online.longlian.app.service.organization.site;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.infra.storage.ImageResizePreset;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.app.mapper.OrganizationMapper;
import online.longlian.app.mapper.OrganizationSiteMapper;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.common.ResourceBindParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteCreateParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteDeleteParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteListParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteResultBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteStatusParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteUpdateParamsBO;
import online.longlian.app.pojo.entity.Organization;
import online.longlian.app.pojo.entity.OrganizationSite;
import online.longlian.common.enumeration.Status;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class OrganizationSiteService {

    public static final String SITE_ICON_BIZ_TYPE = "site_icon";
    private static final Pattern LUCIDE_ICON_PATTERN = Pattern.compile("^[A-Z][A-Za-z0-9]*$");

    private final OrganizationSiteMapper organizationSiteMapper;
    private final OrganizationMapper organizationMapper;
    private final ResourceService resourceService;
    private final Clock clock;

    public PageResultBO<OrganizationSiteResultBO> listAdminSites(OrganizationSiteListParamsBO params) {
        Page<OrganizationSite> page = new Page<>(params.getPage().getPageNum(), params.getPage().getPageSize());
        Page<OrganizationSite> sitePage = organizationSiteMapper.selectAdminPage(
                page, params.getOrgId(), params.getKeyword());
        return new PageResultBO<>(toResultList(sitePage.getRecords()), sitePage.getTotal());
    }

    public List<OrganizationSiteResultBO> listEnabledSites(Long orgId) {
        if (!organizationMapper.isSiteNavigationEnabled(orgId)) {
            return List.of();
        }
        return toResultList(organizationSiteMapper.selectEnabledByOrgId(orgId));
    }

    public boolean isSiteNavigationEnabled(Long orgId) {
        return organizationMapper.isSiteNavigationEnabled(orgId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateSiteNavigationEnabled(Long orgId, boolean enabled) {
        Organization organization = organizationMapper.selectById(orgId);
        if (organization == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "组织不存在");
        }
        organizationMapper.updateSiteNavigationEnabled(orgId, enabled, LocalDateTime.now(clock));
    }

    public List<String> listGroupNames(Long orgId) {
        return organizationSiteMapper.selectDistinctGroupsByOrgId(orgId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void createSite(OrganizationSiteCreateParamsBO params) {
        String name = normalizeRequiredName(params.getName());
        String url = normalizeAndValidateUrl(params.getUrl());
        String groupName = normalizeOptionalText(params.getGroupName(), 32, "分组名称不能超过 32 个字符");
        String icon = normalizeAndValidateIcon(params.getIcon());
        Long iconFileId = normalizeAndValidateIconFileId(params.getIconFileId());
        rejectConflictingIcon(icon, iconFileId);
        String description = normalizeOptionalText(params.getDescription(), 200, "站点说明不能超过 200 个字符");

        LocalDateTime now = LocalDateTime.now(clock);
        OrganizationSite site = OrganizationSite.builder()
                .orgId(params.getOrgId())
                .name(name)
                .url(url)
                .groupName(groupName)
                .icon(icon)
                .iconFileId(iconFileId)
                .description(description)
                .resident(Boolean.TRUE.equals(params.getResident()))
                .priority(params.getPriority() == null ? 0 : params.getPriority())
                .status(Status.ENABLED)
                .creatorId(params.getCreatorId())
                .createdAt(now)
                .updatedAt(now)
                .build();
        organizationSiteMapper.insert(site);
        if (iconFileId != null) {
            resourceService.bindBizResource(ResourceBindParamsBO.builder()
                    .resourceId(iconFileId)
                    .bizType(SITE_ICON_BIZ_TYPE)
                    .bizId(site.getId())
                    .creatorId(params.getCreatorId())
                    .orgId(params.getOrgId())
                    .build());
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateSite(OrganizationSiteUpdateParamsBO params) {
        OrganizationSite existing = requireOwnedSite(params.getSiteId(), params.getOrgId());
        String name = normalizeRequiredName(params.getName());
        String url = normalizeAndValidateUrl(params.getUrl());
        String groupName = normalizeOptionalText(params.getGroupName(), 32, "分组名称不能超过 32 个字符");
        String icon = normalizeAndValidateIcon(params.getIcon());
        Long iconFileId = normalizeAndValidateIconFileId(params.getIconFileId());
        rejectConflictingIcon(icon, iconFileId);
        String description = normalizeOptionalText(params.getDescription(), 200, "站点说明不能超过 200 个字符");

        if (iconFileId != null && !iconFileId.equals(existing.getIconFileId())) {
            resourceService.bindBizResource(ResourceBindParamsBO.builder()
                    .resourceId(iconFileId)
                    .bizType(SITE_ICON_BIZ_TYPE)
                    .bizId(existing.getId())
                    .creatorId(params.getOperatorId())
                    .orgId(params.getOrgId())
                    .build());
        }

        organizationSiteMapper.updateSiteFields(
                existing.getId(),
                name,
                url,
                groupName,
                icon,
                iconFileId,
                description,
                params.getResident(),
                params.getPriority(),
                LocalDateTime.now(clock));
    }

    @Transactional(rollbackFor = Exception.class)
    public void changeSiteStatus(OrganizationSiteStatusParamsBO params) {
        OrganizationSite existing = requireOwnedSite(params.getSiteId(), params.getOrgId());
        organizationSiteMapper.updateSiteStatus(existing.getId(), params.getStatus(), LocalDateTime.now(clock));
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteSite(OrganizationSiteDeleteParamsBO params) {
        OrganizationSite existing = requireOwnedSite(params.getSiteId(), params.getOrgId());
        organizationSiteMapper.deleteById(existing.getId());
    }

    private OrganizationSite requireOwnedSite(Long siteId, Long orgId) {
        OrganizationSite site = organizationSiteMapper.selectById(siteId);
        if (site == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "站点不存在");
        }
        if (!site.getOrgId().equals(orgId)) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "无权操作该站点");
        }
        return site;
    }

    private static String normalizeRequiredName(String name) {
        if (name == null || name.isBlank()) {
            throw new AppException(ResultCode.PARAM_ERROR, "站点名称不能为空");
        }
        String trimmed = name.trim();
        if (trimmed.length() > 50) {
            throw new AppException(ResultCode.PARAM_ERROR, "站点名称不能超过 50 个字符");
        }
        return trimmed;
    }

    private static String normalizeAndValidateUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new AppException(ResultCode.PARAM_ERROR, "跳转地址不能为空");
        }
        String trimmed = rawUrl.strip();
        if (trimmed.length() > 500) {
            throw new AppException(ResultCode.PARAM_ERROR, "跳转地址不能超过 500 个字符");
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (Character.isWhitespace(ch) || Character.isISOControl(ch)) {
                throw new AppException(ResultCode.PARAM_ERROR, "跳转地址格式不合法");
            }
        }
        try {
            URI uri = new URI(trimmed);
            String scheme = uri.getScheme();
            String authority = uri.getRawAuthority();
            if (scheme == null
                    || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))
                    || authority == null
                    || authority.isBlank()) {
                throw new AppException(ResultCode.PARAM_ERROR, "跳转地址必须以 http:// 或 https:// 开头");
            }
            return trimmed;
        } catch (URISyntaxException ex) {
            throw new AppException(ResultCode.PARAM_ERROR, "跳转地址格式不合法");
        }
    }

    private static String normalizeAndValidateIcon(String rawIcon) {
        if (rawIcon == null || rawIcon.isBlank()) {
            return null;
        }
        String trimmed = rawIcon.trim();
        if (trimmed.length() > 64 || !LUCIDE_ICON_PATTERN.matcher(trimmed).matches()) {
            throw new AppException(ResultCode.PARAM_ERROR, "图标名称必须为合法的 Lucide 组件名（如 Languages、Globe）");
        }
        return trimmed;
    }

    private static Long normalizeAndValidateIconFileId(Long iconFileId) {
        if (iconFileId == null) {
            return null;
        }
        if (iconFileId <= 0) {
            throw new AppException(ResultCode.PARAM_ERROR, "站点图标文件ID不合法");
        }
        return iconFileId;
    }

    private static void rejectConflictingIcon(String icon, Long iconFileId) {
        if (icon != null && iconFileId != null) {
            throw new AppException(ResultCode.PARAM_ERROR, "内置图标与自定义图片图标不能同时设置");
        }
    }

    private static String normalizeOptionalText(String value, int maxLength, String errorMessage) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new AppException(ResultCode.PARAM_ERROR, errorMessage);
        }
        return trimmed;
    }

    private List<OrganizationSiteResultBO> toResultList(List<OrganizationSite> sites) {
        if (sites == null || sites.isEmpty()) {
            return List.of();
        }
        List<Long> iconFileIds = sites.stream()
                .map(OrganizationSite::getIconFileId)
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        Map<Long, String> iconUrlMap = iconFileIds.isEmpty()
                ? Collections.emptyMap()
                : ImageResizePreset.SITE_ICON.apply(resourceService.getResourceReadUrls(iconFileIds));
        return sites.stream()
                .map(site -> toResultBO(site, site.getIconFileId() != null ? iconUrlMap.get(site.getIconFileId()) : null))
                .toList();
    }

    private static OrganizationSiteResultBO toResultBO(OrganizationSite site, String iconUrl) {
        return OrganizationSiteResultBO.builder()
                .id(site.getId())
                .name(site.getName())
                .url(site.getUrl())
                .groupName(site.getGroupName())
                .icon(site.getIcon())
                .iconFileId(site.getIconFileId())
                .iconUrl(iconUrl)
                .description(site.getDescription())
                .resident(Boolean.TRUE.equals(site.getResident()))
                .priority(site.getPriority())
                .status(site.getStatus())
                .createdAt(site.getCreatedAt())
                .updatedAt(site.getUpdatedAt())
                .build();
    }
}
