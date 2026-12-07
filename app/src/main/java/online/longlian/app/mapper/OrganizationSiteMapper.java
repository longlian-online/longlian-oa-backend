package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.pojo.entity.OrganizationSite;
import online.longlian.common.enumeration.Status;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface OrganizationSiteMapper extends BaseMapper<OrganizationSite> {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class SiteWithGroupRow {
        private Long id;
        private Long orgId;
        private Long groupId;
        private String groupName;
        private Integer groupPriority;
        private String name;
        private String url;
        private String icon;
        private Long iconFileId;
        private String description;
        private Integer priority;
        private Status status;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class GroupSiteCountRow {
        private Long groupId;
        private Long siteCount;
    }

    Page<SiteWithGroupRow> selectAdminPage(
            Page<SiteWithGroupRow> page,
            @Param("orgId") Long orgId,
            @Param("keyword") String keyword);

    List<SiteWithGroupRow> selectEnabledByOrgId(@Param("orgId") Long orgId);

    List<GroupSiteCountRow> countSitesByOrgId(@Param("orgId") Long orgId);

    default void updateSiteFields(
            Long id,
            Long groupId,
            String name,
            String url,
            String icon,
            Long iconFileId,
            String description,
            Integer priority,
            LocalDateTime updatedAt) {
        update(null, new LambdaUpdateWrapper<OrganizationSite>()
                .eq(OrganizationSite::getId, id)
                .set(OrganizationSite::getGroupId, groupId)
                .set(OrganizationSite::getName, name)
                .set(OrganizationSite::getUrl, url)
                .set(OrganizationSite::getIcon, icon)
                .set(OrganizationSite::getIconFileId, iconFileId)
                .set(OrganizationSite::getDescription, description)
                .set(priority != null, OrganizationSite::getPriority, priority)
                .set(OrganizationSite::getUpdatedAt, updatedAt));
    }

    default void updateSiteStatus(Long id, Status status, LocalDateTime updatedAt) {
        update(null, new LambdaUpdateWrapper<OrganizationSite>()
                .eq(OrganizationSite::getId, id)
                .set(OrganizationSite::getStatus, status)
                .set(OrganizationSite::getUpdatedAt, updatedAt));
    }

    default void clearGroupId(Long orgId, Long groupId, LocalDateTime updatedAt) {
        update(null, new LambdaUpdateWrapper<OrganizationSite>()
                .eq(OrganizationSite::getOrgId, orgId)
                .eq(OrganizationSite::getGroupId, groupId)
                .set(OrganizationSite::getGroupId, null)
                .set(OrganizationSite::getUpdatedAt, updatedAt));
    }
}
