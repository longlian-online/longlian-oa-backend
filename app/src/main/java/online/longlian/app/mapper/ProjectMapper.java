package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import online.longlian.app.pojo.bo.app.project.ProjectSearchParamsBO;
import online.longlian.app.pojo.bo.app.project.ProjectSearchResultBO;
import online.longlian.app.pojo.entity.Project;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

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

    /**
     * 标题、别名和 JSON 字段的权重搜索无法用 LambdaQueryWrapper 表达。
     */
    Page<ProjectSearchResultBO> selectSearchPage(Page<ProjectSearchResultBO> page,
                                               @Param("params") ProjectSearchParamsBO params);
}
