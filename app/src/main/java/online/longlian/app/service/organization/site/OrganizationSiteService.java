package online.longlian.app.service.organization.site;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.OrganizationSiteMapper;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteCreateParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteDeleteParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteListParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteResultBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteStatusParamsBO;
import online.longlian.app.pojo.bo.organization.site.OrganizationSiteUpdateParamsBO;
import online.longlian.app.pojo.entity.OrganizationSite;
import online.longlian.common.enumeration.Status;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class OrganizationSiteService {

    private static final Pattern LUCIDE_ICON_PATTERN = Pattern.compile("^[A-Z][A-Za-z0-9]*$");

    private final OrganizationSiteMapper organizationSiteMapper;
    private final Clock clock;

    public PageResultBO<OrganizationSiteResultBO> listAdminSites(OrganizationSiteListParamsBO params) {
        Page<OrganizationSite> page = new Page<>(params.getPage().getPageNum(), params.getPage().getPageSize());
        Page<OrganizationSite> sitePage = organizationSiteMapper.selectAdminPage(
                page, params.getOrgId(), params.getKeyword());
        List<OrganizationSiteResultBO> list = sitePage.getRecords().stream()
                .map(OrganizationSiteService::toResultBO)
                .toList();
        return new PageResultBO<>(list, sitePage.getTotal());
    }

    public List<OrganizationSiteResultBO> listEnabledSites(Long orgId) {
        return organizationSiteMapper.selectEnabledByOrgId(orgId).stream()
                .map(OrganizationSiteService::toResultBO)
                .toList();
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
        String description = normalizeOptionalText(params.getDescription(), 200, "站点说明不能超过 200 个字符");

        LocalDateTime now = LocalDateTime.now(clock);
        OrganizationSite site = OrganizationSite.builder()
                .orgId(params.getOrgId())
                .name(name)
                .url(url)
                .groupName(groupName)
                .icon(icon)
                .description(description)
                .resident(Boolean.TRUE.equals(params.getResident()))
                .priority(params.getPriority() == null ? 0 : params.getPriority())
                .status(Status.ENABLED)
                .creatorId(params.getCreatorId())
                .createdAt(now)
                .updatedAt(now)
                .build();
        organizationSiteMapper.insert(site);
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateSite(OrganizationSiteUpdateParamsBO params) {
        OrganizationSite existing = requireOwnedSite(params.getSiteId(), params.getOrgId());
        String name = normalizeRequiredName(params.getName());
        String url = normalizeAndValidateUrl(params.getUrl());
        String groupName = normalizeOptionalText(params.getGroupName(), 32, "分组名称不能超过 32 个字符");
        String icon = normalizeAndValidateIcon(params.getIcon());
        String description = normalizeOptionalText(params.getDescription(), 200, "站点说明不能超过 200 个字符");

        organizationSiteMapper.updateSiteFields(
                existing.getId(),
                name,
                url,
                groupName,
                icon,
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

    private static OrganizationSiteResultBO toResultBO(OrganizationSite site) {
        return OrganizationSiteResultBO.builder()
                .id(site.getId())
                .name(site.getName())
                .url(site.getUrl())
                .groupName(site.getGroupName())
                .icon(site.getIcon())
                .description(site.getDescription())
                .resident(Boolean.TRUE.equals(site.getResident()))
                .priority(site.getPriority())
                .status(site.getStatus())
                .createdAt(site.getCreatedAt())
                .updatedAt(site.getUpdatedAt())
                .build();
    }
}
