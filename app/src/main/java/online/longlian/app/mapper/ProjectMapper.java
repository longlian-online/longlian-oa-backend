package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import online.longlian.app.pojo.bo.project.ProjectSearchParamsBO;
import online.longlian.app.pojo.bo.project.ProjectSearchResultBO;
import online.longlian.app.pojo.entity.Project;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;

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
