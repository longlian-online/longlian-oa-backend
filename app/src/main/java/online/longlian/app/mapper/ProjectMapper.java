package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import online.longlian.app.common.enumeration.OrgFileSort;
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

    // 联查所属类型，在分页前排除无法打开的目录，保证总数与结果一致。
    Page<ProjectLookupResultBO> selectLookupPage(Page<ProjectLookupResultBO> page,
                                                 @Param("params") ProjectLookupParamsBO params,
                                                 @Param("patterns") List<String> patterns);

    default Page<Project> selectOrgFilePage(Page<Project> page, Long orgId, Long typeId,
                                            OrgFileSort sortBy, SortDirection orderDir) {
        LambdaQueryWrapper<Project> query = new LambdaQueryWrapper<Project>()
                .eq(Project::getOrgId, orgId);
        if (typeId != null) {
            query.eq(Project::getTypeId, typeId);
        }
        if (sortBy == OrgFileSort.CREATED_AT) {
            boolean asc = orderDir == SortDirection.ASC;
            return selectPage(page, query.orderBy(true, asc, Project::getCreatedAt).orderBy(true, asc, Project::getId));
        }
        boolean asc = !(sortBy == OrgFileSort.NAME && orderDir == SortDirection.DESC);
        return selectPage(page, query.orderBy(true, asc, Project::getTitle).orderByAsc(Project::getId));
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
