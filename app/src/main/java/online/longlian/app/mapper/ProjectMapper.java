package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.pojo.bo.project.ProjectSearchParamsBO;
import online.longlian.app.pojo.bo.project.ProjectSearchResultBO;
import online.longlian.app.pojo.bo.project.ProjectLookupParamsBO;
import online.longlian.app.pojo.bo.project.ProjectLookupResultBO;
import online.longlian.app.pojo.entity.Project;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * <p>
 * 企划表 Mapper 接口
 * </p>
 *
 * @author longlian
 * @since 2026-03-17
 */
@Mapper
public interface ProjectMapper extends BaseMapper<Project> {

    // 仅用于时间排序分页（RECENT_SUBMISSION / CREATED_AT）；联查所属类型，在分页前排除无法打开的目录，保证总数与结果一致。
    Page<ProjectLookupResultBO> selectLookupPage(Page<ProjectLookupResultBO> page,
                                                 @Param("params") ProjectLookupParamsBO params,
                                                 @Param("patterns") List<String> patterns);

    // 按名称拼音排序需在应用层使用中文排序规则，拉取轻量目录投影后排序切片。
    List<ProjectLookupResultBO> selectLookupList(@Param("params") ProjectLookupParamsBO params,
                                                 @Param("patterns") List<String> patterns);

    default Page<Project> selectOrgFileCreatedPage(Page<Project> page, Long orgId, Long typeId, SortDirection orderDir) {
        boolean asc = orderDir == SortDirection.ASC;
        return selectPage(page, new LambdaQueryWrapper<Project>()
                .select(Project::getId, Project::getTitle)
                .eq(Project::getOrgId, orgId)
                .eq(Project::getTypeId, typeId)
                .orderBy(true, asc, Project::getCreatedAt)
                .orderBy(true, asc, Project::getId));
    }

    default List<Project> selectOrgFileNameList(Long orgId, Long typeId) {
        return selectList(new LambdaQueryWrapper<Project>()
                .select(Project::getId, Project::getTitle)
                .eq(Project::getOrgId, orgId)
                .eq(Project::getTypeId, typeId));
    }

    default Project selectByIdForUpdate(Long projectId) {
        return selectOne(new LambdaQueryWrapper<Project>()
                .eq(Project::getId, projectId)
                .last("FOR UPDATE"));
    }

    default int updateDefaultTaskTemplateId(Long projectId, Long defaultTaskTemplateId, LocalDateTime updatedAt) {
        return update(null, new LambdaUpdateWrapper<Project>()
                .eq(Project::getId, projectId)
                .set(Project::getDefaultTaskTemplateId, defaultTaskTemplateId)
                .set(Project::getUpdatedAt, updatedAt));
    }

    /**
     * 标题、别名和 JSON 字段的权重搜索无法用 LambdaQueryWrapper 表达。
     */
    Page<ProjectSearchResultBO> selectSearchPage(Page<ProjectSearchResultBO> page,
                                               @Param("params") ProjectSearchParamsBO params);
}
