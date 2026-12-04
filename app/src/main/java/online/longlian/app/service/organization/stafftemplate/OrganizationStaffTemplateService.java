package online.longlian.app.service.organization.stafftemplate;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.OrganizationStaffTemplateMapper;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.organization.stafftemplate.OrganizationStaffTemplateCreateParamsBO;
import online.longlian.app.pojo.bo.organization.stafftemplate.OrganizationStaffTemplateListParamsBO;
import online.longlian.app.pojo.bo.organization.stafftemplate.OrganizationStaffTemplateResultBO;
import online.longlian.app.pojo.bo.organization.stafftemplate.OrganizationStaffTemplateUpdateParamsBO;
import online.longlian.app.pojo.entity.OrganizationStaffTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class OrganizationStaffTemplateService {

    static final int MAX_TEMPLATES_PER_ORG = 50;
    private static final int MAX_NAME_LENGTH = 50;
    private static final int MAX_DESCRIPTION_LENGTH = 200;
    private static final int MAX_HEADER_FOOTER_LENGTH = 1000;
    private static final int MAX_ITEM_TEMPLATE_LENGTH = 500;
    private static final int MAX_SEPARATOR_LENGTH = 32;

    private static final String DEFAULT_GROUP_MODE = "BY_TASK_NAME";
    private static final String DEFAULT_NAME_SOURCE = "STAFF_NAME_FALLBACK_NICKNAME";
    private static final String DEFAULT_INCLUDE_SCOPE = "ALL_CLAIMED";
    private static final String DEFAULT_MEMBER_SEPARATOR = "、";
    private static final String DEFAULT_ITEM_SEPARATOR = "\n\n";

    private static final Set<String> GROUP_MODES = Set.of("BY_TASK_NAME", "BY_STAGE", "BY_MEMBER");
    private static final Set<String> NAME_SOURCES = Set.of("STAFF_NAME_FALLBACK_NICKNAME", "NICKNAME_ONLY");
    private static final Set<String> INCLUDE_SCOPES = Set.of("ALL_CLAIMED", "COMPLETED_ONLY");

    private final OrganizationStaffTemplateMapper organizationStaffTemplateMapper;
    private final Clock clock;

    public PageResultBO<OrganizationStaffTemplateResultBO> listTemplates(OrganizationStaffTemplateListParamsBO params) {
        Page<OrganizationStaffTemplate> page = new Page<>(
                params.getPage().getPageNum(), params.getPage().getPageSize());
        Page<OrganizationStaffTemplate> templatePage = organizationStaffTemplateMapper.selectPageByOrg(
                page, params.getOrgId(), params.getKeyword(), params.getOrderDir());
        List<OrganizationStaffTemplateResultBO> list = templatePage.getRecords().stream()
                .map(this::toResultBO)
                .toList();
        return new PageResultBO<>(list, templatePage.getTotal());
    }

    public OrganizationStaffTemplateResultBO getTemplate(Long orgId, Long templateId) {
        OrganizationStaffTemplate template = requireOwnedTemplate(templateId, orgId);
        return toResultBO(template);
    }

    public List<OrganizationStaffTemplateResultBO> listOrgTemplates(Long orgId) {
        return organizationStaffTemplateMapper.selectListByOrgOrdered(orgId).stream()
                .map(this::toResultBO)
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public OrganizationStaffTemplateResultBO createTemplate(OrganizationStaffTemplateCreateParamsBO params) {
        String name = validateName(params.getName());
        String description = validateOptionalText(params.getDescription(), MAX_DESCRIPTION_LENGTH, "模板描述");
        String groupMode = validateEnum(params.getGroupMode(), DEFAULT_GROUP_MODE, GROUP_MODES, "分组模式");
        String nameSource = validateEnum(params.getNameSource(), DEFAULT_NAME_SOURCE, NAME_SOURCES, "署名来源");
        String includeScope = validateEnum(params.getIncludeScope(), DEFAULT_INCLUDE_SCOPE, INCLUDE_SCOPES, "纳入范围");
        String headerTemplate = validateOptionalText(params.getHeaderTemplate(), MAX_HEADER_FOOTER_LENGTH, "头部模板");
        String itemTemplate = validateItemTemplate(params.getItemTemplate());
        String footerTemplate = validateOptionalText(params.getFooterTemplate(), MAX_HEADER_FOOTER_LENGTH, "尾部模板");
        String memberSeparator = validateSeparator(params.getMemberSeparator(), DEFAULT_MEMBER_SEPARATOR, "成员分隔符");
        String itemSeparator = validateSeparator(params.getItemSeparator(), DEFAULT_ITEM_SEPARATOR, "条目分隔符");
        int priority = params.getPriority() == null ? 0 : params.getPriority();

        long existingCount = organizationStaffTemplateMapper.countByOrgId(params.getOrgId());
        if (existingCount >= MAX_TEMPLATES_PER_ORG) {
            throw new AppException(ResultCode.OPERATION_FAIL, "每个组织最多配置 " + MAX_TEMPLATES_PER_ORG + " 个 Staff 名单模板");
        }
        if (organizationStaffTemplateMapper.existsByOrgIdAndName(params.getOrgId(), name, null)) {
            throw new AppException(ResultCode.OPERATION_FAIL, "模板名称已存在");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        boolean isDefault = existingCount == 0 || Boolean.TRUE.equals(params.getIsDefault());
        if (isDefault && existingCount > 0) {
            organizationStaffTemplateMapper.clearDefaultByOrgId(params.getOrgId(), now);
        }

        OrganizationStaffTemplate entity = OrganizationStaffTemplate.builder()
                .orgId(params.getOrgId())
                .name(name)
                .description(description)
                .groupMode(groupMode)
                .nameSource(nameSource)
                .includeScope(includeScope)
                .headerTemplate(headerTemplate)
                .itemTemplate(itemTemplate)
                .footerTemplate(footerTemplate)
                .memberSeparator(memberSeparator)
                .itemSeparator(itemSeparator)
                .isDefault(toByteFlag(isDefault))
                .priority(priority)
                .creatorId(params.getCreatorId())
                .createdAt(now)
                .updatedAt(now)
                .build();
        organizationStaffTemplateMapper.insert(entity);
        return toResultBO(entity);
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateTemplate(OrganizationStaffTemplateUpdateParamsBO params) {
        OrganizationStaffTemplate existing = requireOwnedTemplate(params.getTemplateId(), params.getOrgId());

        String name = validateName(params.getName());
        String description = validateOptionalText(params.getDescription(), MAX_DESCRIPTION_LENGTH, "模板描述");
        String groupMode = validateEnum(
                params.getGroupMode(), existing.getGroupMode(), GROUP_MODES, "分组模式");
        String nameSource = validateEnum(
                params.getNameSource(), existing.getNameSource(), NAME_SOURCES, "署名来源");
        String includeScope = validateEnum(
                params.getIncludeScope(), existing.getIncludeScope(), INCLUDE_SCOPES, "纳入范围");
        String headerTemplate = validateOptionalText(params.getHeaderTemplate(), MAX_HEADER_FOOTER_LENGTH, "头部模板");
        String itemTemplate = validateItemTemplate(params.getItemTemplate());
        String footerTemplate = validateOptionalText(params.getFooterTemplate(), MAX_HEADER_FOOTER_LENGTH, "尾部模板");
        String memberSeparator = validateSeparator(
                params.getMemberSeparator(), existing.getMemberSeparator(), "成员分隔符");
        String itemSeparator = validateSeparator(
                params.getItemSeparator(), existing.getItemSeparator(), "条目分隔符");
        int priority = params.getPriority() == null ? existing.getPriority() : params.getPriority();

        if (organizationStaffTemplateMapper.existsByOrgIdAndName(params.getOrgId(), name, existing.getId())) {
            throw new AppException(ResultCode.OPERATION_FAIL, "模板名称已存在");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        boolean isDefault = params.getIsDefault() != null
                ? params.getIsDefault()
                : isDefaultFlag(existing.getIsDefault());
        if (Boolean.TRUE.equals(params.getIsDefault())) {
            organizationStaffTemplateMapper.clearDefaultByOrgId(params.getOrgId(), now);
        }

        OrganizationStaffTemplate updated = OrganizationStaffTemplate.builder()
                .id(existing.getId())
                .name(name)
                .description(description)
                .groupMode(groupMode)
                .nameSource(nameSource)
                .includeScope(includeScope)
                .headerTemplate(headerTemplate)
                .itemTemplate(itemTemplate)
                .footerTemplate(footerTemplate)
                .memberSeparator(memberSeparator)
                .itemSeparator(itemSeparator)
                .isDefault(toByteFlag(isDefault))
                .priority(priority)
                .updatedAt(now)
                .build();
        organizationStaffTemplateMapper.updateTemplate(updated);
    }

    @Transactional(rollbackFor = Exception.class)
    public void setDefaultTemplate(Long orgId, Long templateId) {
        OrganizationStaffTemplate existing = requireOwnedTemplate(templateId, orgId);
        LocalDateTime now = LocalDateTime.now(clock);
        organizationStaffTemplateMapper.clearDefaultByOrgId(orgId, now);
        organizationStaffTemplateMapper.setDefaultById(existing.getId(), now);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteTemplate(Long orgId, Long templateId) {
        OrganizationStaffTemplate existing = requireOwnedTemplate(templateId, orgId);
        organizationStaffTemplateMapper.deleteById(existing.getId());
    }

    private OrganizationStaffTemplate requireOwnedTemplate(Long templateId, Long orgId) {
        OrganizationStaffTemplate template = organizationStaffTemplateMapper.selectById(templateId);
        if (template == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "Staff 名单模板不存在");
        }
        if (!template.getOrgId().equals(orgId)) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "无权操作该 Staff 名单模板");
        }
        return template;
    }

    private String validateName(String name) {
        if (name == null || name.isBlank()) {
            throw new AppException(ResultCode.PARAM_ERROR, "模板名称不能为空");
        }
        String trimmed = name.trim();
        if (trimmed.length() > MAX_NAME_LENGTH) {
            throw new AppException(ResultCode.PARAM_ERROR, "模板名称不能超过 " + MAX_NAME_LENGTH + " 个字符");
        }
        return trimmed;
    }

    private String validateItemTemplate(String itemTemplate) {
        if (itemTemplate == null || itemTemplate.isBlank()) {
            throw new AppException(ResultCode.PARAM_ERROR, "条目模板不能为空");
        }
        if (itemTemplate.length() > MAX_ITEM_TEMPLATE_LENGTH) {
            throw new AppException(ResultCode.PARAM_ERROR, "条目模板不能超过 " + MAX_ITEM_TEMPLATE_LENGTH + " 个字符");
        }
        return itemTemplate;
    }

    private String validateOptionalText(String value, int maxLength, String label) {
        if (value == null) {
            return "";
        }
        if (value.length() > maxLength) {
            throw new AppException(ResultCode.PARAM_ERROR, label + "不能超过 " + maxLength + " 个字符");
        }
        return value;
    }

    private String validateSeparator(String value, String fallback, String label) {
        String resolved = value == null ? fallback : value;
        if (resolved.length() > MAX_SEPARATOR_LENGTH) {
            throw new AppException(ResultCode.PARAM_ERROR, label + "不能超过 " + MAX_SEPARATOR_LENGTH + " 个字符");
        }
        return resolved;
    }

    private String validateEnum(String value, String fallback, Set<String> allowed, String label) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        String trimmed = value.trim();
        if (!allowed.contains(trimmed)) {
            throw new AppException(ResultCode.PARAM_ERROR, label + "不合法");
        }
        return trimmed;
    }

    private byte toByteFlag(boolean value) {
        return value ? (byte) 1 : (byte) 0;
    }

    private boolean isDefaultFlag(Byte value) {
        return value != null && value == (byte) 1;
    }

    private OrganizationStaffTemplateResultBO toResultBO(OrganizationStaffTemplate entity) {
        return OrganizationStaffTemplateResultBO.builder()
                .id(entity.getId())
                .name(entity.getName())
                .description(entity.getDescription())
                .groupMode(entity.getGroupMode())
                .nameSource(entity.getNameSource())
                .includeScope(entity.getIncludeScope())
                .headerTemplate(entity.getHeaderTemplate())
                .itemTemplate(entity.getItemTemplate())
                .footerTemplate(entity.getFooterTemplate())
                .memberSeparator(entity.getMemberSeparator())
                .itemSeparator(entity.getItemSeparator())
                .isDefault(isDefaultFlag(entity.getIsDefault()))
                .priority(entity.getPriority())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }
}
