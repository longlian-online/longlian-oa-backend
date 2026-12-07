package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import online.longlian.app.pojo.entity.ProjectTaskAssignee;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

/**
 * <p>
 * 企划原子任务默认分工表 Mapper 接口
 * </p>
 *
 * @author longlian
 * @since
 */
@Mapper
public interface ProjectTaskAssigneeMapper extends BaseMapper<ProjectTaskAssignee> {

    default List<ProjectTaskAssignee> listByProjectId(Long projectId) {
        return selectList(new LambdaQueryWrapper<ProjectTaskAssignee>()
                .eq(ProjectTaskAssignee::getProjectId, projectId)
                .orderByAsc(ProjectTaskAssignee::getId));
    }

    default int deleteByProjectId(Long projectId) {
        return delete(new LambdaQueryWrapper<ProjectTaskAssignee>()
                .eq(ProjectTaskAssignee::getProjectId, projectId));
    }

    default int deleteByBaseTaskId(Long baseTaskId) {
        return delete(new LambdaQueryWrapper<ProjectTaskAssignee>()
                .eq(ProjectTaskAssignee::getBaseTaskId, baseTaskId));
    }
}
