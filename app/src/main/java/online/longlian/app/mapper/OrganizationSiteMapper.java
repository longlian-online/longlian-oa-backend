package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import online.longlian.app.pojo.entity.OrganizationSite;
import online.longlian.common.enumeration.Status;
import org.apache.ibatis.annotations.Mapper;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Mapper
public interface OrganizationSiteMapper extends BaseMapper<OrganizationSite> {

    default Page<OrganizationSite> selectAdminPage(Page<OrganizationSite> page, Long orgId, String keyword) {
        LambdaQueryWrapper<OrganizationSite> wrapper = new LambdaQueryWrapper<OrganizationSite>()
                .eq(OrganizationSite::getOrgId, orgId);
        if (StringUtils.hasText(keyword)) {
            String trimmed = keyword.trim();
            wrapper.and(q -> q.like(OrganizationSite::getName, trimmed)
                    .or()
                    .like(OrganizationSite::getUrl, trimmed)
                    .or()
                    .like(OrganizationSite::getGroupName, trimmed)
                    .or()
                    .like(OrganizationSite::getDescription, trimmed));
        }
        wrapper.orderByDesc(OrganizationSite::getResident)
                .orderByDesc(OrganizationSite::getPriority)
                .orderByDesc(OrganizationSite::getCreatedAt)
                .orderByDesc(OrganizationSite::getId);
        return selectPage(page, wrapper);
    }

    default List<OrganizationSite> selectEnabledByOrgId(Long orgId) {
        return selectList(new LambdaQueryWrapper<OrganizationSite>()
                .eq(OrganizationSite::getOrgId, orgId)
                .eq(OrganizationSite::getStatus, Status.ENABLED)
                .orderByDesc(OrganizationSite::getResident)
                .orderByDesc(OrganizationSite::getPriority)
                .orderByAsc(OrganizationSite::getId));
    }

    default List<String> selectDistinctGroupsByOrgId(Long orgId) {
        return selectList(new LambdaQueryWrapper<OrganizationSite>()
                        .select(OrganizationSite::getGroupName)
                        .eq(OrganizationSite::getOrgId, orgId)
                        .isNotNull(OrganizationSite::getGroupName)
                        .orderByDesc(OrganizationSite::getPriority)
                        .orderByAsc(OrganizationSite::getId))
                .stream()
                .map(OrganizationSite::getGroupName)
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .distinct()
                .toList();
    }

    default void updateSiteFields(
            Long id,
            String name,
            String url,
            String groupName,
            String icon,
            Long iconFileId,
            String description,
            Boolean resident,
            Integer priority,
            LocalDateTime updatedAt) {
        LambdaUpdateWrapper<OrganizationSite> update = new LambdaUpdateWrapper<OrganizationSite>()
                .eq(OrganizationSite::getId, id)
                .set(OrganizationSite::getName, name)
                .set(OrganizationSite::getUrl, url)
                .set(OrganizationSite::getGroupName, groupName)
                .set(OrganizationSite::getIcon, icon)
                .set(OrganizationSite::getIconFileId, iconFileId)
                .set(OrganizationSite::getDescription, description)
                .set(resident != null, OrganizationSite::getResident, resident)
                .set(priority != null, OrganizationSite::getPriority, priority)
                .set(OrganizationSite::getUpdatedAt, updatedAt);
        update(null, update);
    }

    default void updateSiteStatus(Long id, Status status, LocalDateTime updatedAt) {
        update(null, new LambdaUpdateWrapper<OrganizationSite>()
                .eq(OrganizationSite::getId, id)
                .set(OrganizationSite::getStatus, status)
                .set(OrganizationSite::getUpdatedAt, updatedAt));
    }
}
