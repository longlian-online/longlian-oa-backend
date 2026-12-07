package online.longlian.app.service.organization.site;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.infra.storage.ImageResizePreset;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.app.mapper.OrganizationMapper;
import online.longlian.app.mapper.OrganizationSiteGroupMapper;
import online.longlian.app.mapper.OrganizationSiteMapper;
import online.longlian.app.mapper.OrganizationSiteMapper.GroupSiteCountRow;
import online.longlian.app.mapper.OrganizationSiteMapper.SiteWithGroupRow;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.common.ResourceBindParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteCreateParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteDeleteParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteGroupCreateParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteGroupDeleteParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteGroupResultBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteGroupUpdateParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteListParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteResultBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteStatusParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteUpdateParamsBO;
import online.longlian.app.pojo.entity.Organization;
import online.longlian.app.pojo.entity.OrganizationSite;
import online.longlian.app.pojo.entity.OrganizationSiteGroup;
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
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class OrganizationSiteService {

    public static final String SITE_ICON_BIZ_TYPE = "site_icon";
    public static final String RESERVED_UNGROUPED_NAME = "其他";
    private static final Pattern LUCIDE_ICON_PATTERN = Pattern.compile("^[A-Z][A-Za-z0-9]*$");

    private final OrganizationSiteMapper organizationSiteMapper;
    private final OrganizationSiteGroupMapper organizationSiteGroupMapper;
    private final OrganizationMapper organizationMapper;
    private final ResourceService resourceService;
    private final Clock clock;

    public PageResultBO<OrganizationSiteResultBO> listAdminSites(OrganizationSiteListParamsBO params) {
        Page<SiteWithGroupRow> page = new Page<>(params.getPage().getPageNum(), params.getPage().getPageSize());
        String normalizedKeyword = normalizeOptionalKeyword(params.getKeyword());
        Page<SiteWithGroupRow> sitePage = organizationSiteMapper.selectAdminPage(
                page, params.getOrgId(), normalizedKeyword);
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

    public List<OrganizationSiteGroupResultBO> listSiteGroups(Long orgId) {
        List<OrganizationSiteGroup> groups = organizationSiteGroupMapper.selectByOrgId(orgId);
        if (groups.isEmpty()) {
            return List.of();
        }
        Map<Long, Long> countMap = organizationSiteMapper.countSitesByOrgId(orgId).stream()
                .collect(Collectors.toMap(GroupSiteCountRow::getGroupId, GroupSiteCountRow::getSiteCount));
        return groups.stream()
                .map(group -> OrganizationSiteGroupResultBO.builder()
                        .id(group.getId())
                        .name(group.getName())
                        .priority(group.getPriority())
                        .siteCount(countMap.getOrDefault(group.getId(), 0L))
                        .createdAt(group.getCreatedAt())
                        .updatedAt(group.getUpdatedAt())
                        .build())
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public void createSiteGroup(OrganizationSiteGroupCreateParamsBO params) {
        String name = normalizeAndValidateGroupName(params.getName());
        if (organizationSiteGroupMapper.existsByName(params.getOrgId(), name, null)) {
            throw new AppException(ResultCode.PARAM_ERROR, "该组织下已存在同名站点分组");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        OrganizationSiteGroup group = OrganizationSiteGroup.builder()
                .orgId(params.getOrgId())
                .name(name)
                .priority(params.getPriority() == null ? 0 : params.getPriority())
                .creatorId(params.getCreatorId())
                .createdAt(now)
                .updatedAt(now)
                .build();
        organizationSiteGroupMapper.insert(group);
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateSiteGroup(OrganizationSiteGroupUpdateParamsBO params) {
        OrganizationSiteGroup existing = requireOwnedGroup(params.getGroupId(), params.getOrgId());
        String name = normalizeAndValidateGroupName(params.getName());
        if (organizationSiteGroupMapper.existsByName(params.getOrgId(), name, existing.getId())) {
            throw new AppException(ResultCode.PARAM_ERROR, "该组织下已存在同名站点分组");
        }
        organizationSiteGroupMapper.updateGroupFields(
                existing.getId(),
                name,
                params.getPriority(),
                LocalDateTime.now(clock));
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteSiteGroup(OrganizationSiteGroupDeleteParamsBO params) {
        OrganizationSiteGroup existing = requireOwnedGroup(params.getGroupId(), params.getOrgId());
        organizationSiteMapper.clearGroupId(params.getOrgId(), existing.getId(), LocalDateTime.now(clock));
        organizationSiteGroupMapper.deleteById(existing.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public void createSite(OrganizationSiteCreateParamsBO params) {
        String name = normalizeRequiredName(params.getName());
        String url = normalizeAndValidateUrl(params.getUrl());
        Long groupId = resolveValidatedGroupId(params.getGroupId(), params.getOrgId());
        String icon = normalizeAndValidateIcon(params.getIcon());
        Long iconFileId = normalizeAndValidateIconFileId(params.getIconFileId());
        rejectConflictingIcon(icon, iconFileId);
        String description = normalizeOptionalText(params.getDescription(), 200, "站点说明不能超过 200 个字符");

        LocalDateTime now = LocalDateTime.now(clock);
        OrganizationSite site = OrganizationSite.builder()
                .orgId(params.getOrgId())
                .groupId(groupId)
                .name(name)
                .url(url)
                .icon(icon)
                .iconFileId(iconFileId)
                .description(description)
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
        Long groupId = resolveValidatedGroupId(params.getGroupId(), params.getOrgId());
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
                groupId,
                name,
                url,
                icon,
                iconFileId,
                description,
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

    private Long resolveValidatedGroupId(Long groupId, Long orgId) {
        if (groupId == null) {
            return null;
        }
        if (groupId <= 0) {
            throw new AppException(ResultCode.PARAM_ERROR, "站点分组ID不合法");
        }
        return requireOwnedGroup(groupId, orgId).getId();
    }

    private OrganizationSiteGroup requireOwnedGroup(Long groupId, Long orgId) {
        OrganizationSiteGroup group = organizationSiteGroupMapper.selectById(groupId);
        if (group == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "站点分组不存在");
        }
        if (!group.getOrgId().equals(orgId)) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "无权操作该站点分组");
        }
        return group;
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

    private static String normalizeAndValidateGroupName(String name) {
        if (name == null || name.isBlank()) {
            throw new AppException(ResultCode.PARAM_ERROR, "分组名称不能为空");
        }
        String trimmed = name.trim();
        if (trimmed.length() > 32) {
            throw new AppException(ResultCode.PARAM_ERROR, "分组名称不能超过 32 个字符");
        }
        if (RESERVED_UNGROUPED_NAME.equals(trimmed)) {
            throw new AppException(ResultCode.PARAM_ERROR, "「其他」为未分组默认名称，请使用其他分组名称");
        }
        return trimmed;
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
                    || authority == null) {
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

    private static String normalizeOptionalKeyword(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        return keyword.trim();
    }

    private List<OrganizationSiteResultBO> toResultList(List<SiteWithGroupRow> sites) {
        if (sites == null || sites.isEmpty()) {
            return List.of();
        }
        List<Long> iconFileIds = sites.stream()
                .map(SiteWithGroupRow::getIconFileId)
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

    private static OrganizationSiteResultBO toResultBO(SiteWithGroupRow site, String iconUrl) {
        return OrganizationSiteResultBO.builder()
                .id(site.getId())
                .groupId(site.getGroupId())
                .groupName(site.getGroupName())
                .groupPriority(site.getGroupPriority())
                .name(site.getName())
                .url(site.getUrl())
                .icon(site.getIcon())
                .iconFileId(site.getIconFileId())
                .iconUrl(iconUrl)
                .description(site.getDescription())
                .priority(site.getPriority())
                .status(site.getStatus())
                .createdAt(site.getCreatedAt())
                .updatedAt(site.getUpdatedAt())
                .build();
    }
}
