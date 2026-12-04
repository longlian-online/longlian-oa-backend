package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.pojo.entity.OrganizationStaffTemplate;
import org.apache.ibatis.annotations.Mapper;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/**
 * <p>
 * 组织自定义 Staff 名单模板表 Mapper 接口
 * </p>
 *
 * @author longlian
 * @since
 */
@Mapper
public interface OrganizationStaffTemplateMapper extends BaseMapper<OrganizationStaffTemplate> {

    default Page<OrganizationStaffTemplate> selectPageByOrg(
            Page<OrganizationStaffTemplate> page, Long orgId, String keyword, SortDirection orderDir) {
        LambdaQueryWrapper<OrganizationStaffTemplate> query = new LambdaQueryWrapper<OrganizationStaffTemplate>()
                .eq(OrganizationStaffTemplate::getOrgId, orgId);
        if (StringUtils.hasText(keyword)) {
            query.like(OrganizationStaffTemplate::getName, keyword.trim());
        }
        if (orderDir == SortDirection.ASC) {
            query.orderByAsc(OrganizationStaffTemplate::getCreatedAt, OrganizationStaffTemplate::getId);
        } else {
            query.orderByDesc(OrganizationStaffTemplate::getCreatedAt, OrganizationStaffTemplate::getId);
        }
        return selectPage(page, query);
    }

    default List<OrganizationStaffTemplate> selectListByOrgOrdered(Long orgId) {
        return selectList(new LambdaQueryWrapper<OrganizationStaffTemplate>()
                .eq(OrganizationStaffTemplate::getOrgId, orgId)
                .orderByDesc(OrganizationStaffTemplate::getIsDefault)
                .orderByDesc(OrganizationStaffTemplate::getPriority)
                .orderByAsc(OrganizationStaffTemplate::getId));
    }

    default long countByOrgId(Long orgId) {
        return selectCount(new LambdaQueryWrapper<OrganizationStaffTemplate>()
                .eq(OrganizationStaffTemplate::getOrgId, orgId));
    }

    default boolean existsByOrgIdAndName(Long orgId, String name, Long excludeId) {
        return selectCount(new LambdaQueryWrapper<OrganizationStaffTemplate>()
                .eq(OrganizationStaffTemplate::getOrgId, orgId)
                .eq(OrganizationStaffTemplate::getName, name)
                .ne(excludeId != null, OrganizationStaffTemplate::getId, excludeId)) > 0;
    }

    default int clearDefaultByOrgId(Long orgId, LocalDateTime updatedAt) {
        return update(null, new LambdaUpdateWrapper<OrganizationStaffTemplate>()
                .eq(OrganizationStaffTemplate::getOrgId, orgId)
                .eq(OrganizationStaffTemplate::getIsDefault, (byte) 1)
                .set(OrganizationStaffTemplate::getIsDefault, (byte) 0)
                .set(OrganizationStaffTemplate::getUpdatedAt, updatedAt));
    }

    default int setDefaultById(Long templateId, LocalDateTime updatedAt) {
        return update(null, new LambdaUpdateWrapper<OrganizationStaffTemplate>()
                .eq(OrganizationStaffTemplate::getId, templateId)
                .set(OrganizationStaffTemplate::getIsDefault, (byte) 1)
                .set(OrganizationStaffTemplate::getUpdatedAt, updatedAt));
    }

    default int updateTemplate(OrganizationStaffTemplate template) {
        return update(null, new LambdaUpdateWrapper<OrganizationStaffTemplate>()
                .eq(OrganizationStaffTemplate::getId, template.getId())
                .set(OrganizationStaffTemplate::getName, template.getName())
                .set(OrganizationStaffTemplate::getDescription, template.getDescription())
                .set(OrganizationStaffTemplate::getGroupMode, template.getGroupMode())
                .set(OrganizationStaffTemplate::getNameSource, template.getNameSource())
                .set(OrganizationStaffTemplate::getIncludeScope, template.getIncludeScope())
                .set(OrganizationStaffTemplate::getHeaderTemplate, template.getHeaderTemplate())
                .set(OrganizationStaffTemplate::getItemTemplate, template.getItemTemplate())
                .set(OrganizationStaffTemplate::getFooterTemplate, template.getFooterTemplate())
                .set(OrganizationStaffTemplate::getMemberSeparator, template.getMemberSeparator())
                .set(OrganizationStaffTemplate::getItemSeparator, template.getItemSeparator())
                .set(OrganizationStaffTemplate::getIsDefault, template.getIsDefault())
                .set(OrganizationStaffTemplate::getPriority, template.getPriority())
                .set(OrganizationStaffTemplate::getUpdatedAt, template.getUpdatedAt()));
    }
}
