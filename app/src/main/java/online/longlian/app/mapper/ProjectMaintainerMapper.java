package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import online.longlian.app.pojo.entity.ProjectMaintainer;
import org.apache.ibatis.annotations.Mapper;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * <p>
 * 企划维护者关联表 Mapper 接口
 * </p>
 *
 * @author longlian
 * @since
 */
@Mapper
public interface ProjectMaintainerMapper extends BaseMapper<ProjectMaintainer> {

    default boolean existsByProjectIdAndUserId(Long projectId, Long userId) {
        if (projectId == null || userId == null) {
            return false;
        }
        return selectCount(new LambdaQueryWrapper<ProjectMaintainer>()
                .eq(ProjectMaintainer::getProjectId, projectId)
                .eq(ProjectMaintainer::getUserId, userId)) > 0;
    }

    default long countByProjectId(Long projectId) {
        return selectCount(new LambdaQueryWrapper<ProjectMaintainer>()
                .eq(ProjectMaintainer::getProjectId, projectId));
    }

    default List<ProjectMaintainer> listByProjectId(Long projectId) {
        return selectList(new LambdaQueryWrapper<ProjectMaintainer>()
                .eq(ProjectMaintainer::getProjectId, projectId)
                .orderByAsc(ProjectMaintainer::getUserId)
                .orderByAsc(ProjectMaintainer::getId));
    }

    default Set<Long> findProjectIdsByOrgAndUser(Long orgId, Long userId, Collection<Long> projectIds) {
        if (orgId == null || userId == null || projectIds == null || projectIds.isEmpty()) {
            return Set.of();
        }
        return selectList(new LambdaQueryWrapper<ProjectMaintainer>()
                .select(ProjectMaintainer::getProjectId)
                .eq(ProjectMaintainer::getOrgId, orgId)
                .eq(ProjectMaintainer::getUserId, userId)
                .in(ProjectMaintainer::getProjectId, projectIds))
                .stream()
                .map(ProjectMaintainer::getProjectId)
                .collect(Collectors.toSet());
    }

    default int deleteByProjectIdAndUserId(Long projectId, Long userId) {
        return delete(new LambdaQueryWrapper<ProjectMaintainer>()
                .eq(ProjectMaintainer::getProjectId, projectId)
                .eq(ProjectMaintainer::getUserId, userId));
    }

    default int deleteByProjectIdAndUserIds(Long projectId, Collection<Long> userIds) {
        if (projectId == null || userIds == null || userIds.isEmpty()) {
            return 0;
        }
        return delete(new LambdaQueryWrapper<ProjectMaintainer>()
                .eq(ProjectMaintainer::getProjectId, projectId)
                .in(ProjectMaintainer::getUserId, userIds));
    }

    default int deleteByProjectId(Long projectId) {
        return delete(new LambdaQueryWrapper<ProjectMaintainer>()
                .eq(ProjectMaintainer::getProjectId, projectId));
    }
}
