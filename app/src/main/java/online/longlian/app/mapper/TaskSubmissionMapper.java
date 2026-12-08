package online.longlian.app.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import online.longlian.app.pojo.bo.workflow.mytask.MySubmissionRowBO;
import online.longlian.app.pojo.bo.workflow.mytask.MySubmissionSearchParamsBO;
import online.longlian.app.pojo.entity.TaskSubmission;
import online.longlian.app.pojo.bo.project.workshop.ProjectLatestSubmissionBO;
import online.longlian.common.enumeration.TaskSubmissionStatus;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

/**
 * <p>
 * 任务提交记录表 Mapper 接口
 * </p>
 *
 * @author longlian
 * @since 2026-03-17
 */
@Mapper
public interface TaskSubmissionMapper extends BaseMapper<TaskSubmission> {

    default long countByTaskInstanceId(Long taskInstanceId) {
        Long count = selectCount(new LambdaQueryWrapper<TaskSubmission>()
                .eq(TaskSubmission::getTaskInstanceId, taskInstanceId));
        return count == null ? 0L : count;
    }

    default Integer selectLatestVersionNoForUpdate(Long taskInstanceId) {
        TaskSubmission latest = selectOne(new LambdaQueryWrapper<TaskSubmission>()
                .select(TaskSubmission::getVersionNo)
                .eq(TaskSubmission::getTaskInstanceId, taskInstanceId)
                .orderByDesc(TaskSubmission::getVersionNo)
                .last("LIMIT 1 FOR UPDATE"));
        return latest == null ? null : latest.getVersionNo();
    }

    // 删除保护按“曾提交过”判断，必须包含软删记录；BaseMapper 的逻辑删除过滤无法表达该查询。
    @Select("""
            <script>
            SELECT DISTINCT item_id FROM task_submission
            WHERE item_id IN
            <foreach collection="itemIds" item="itemId" open="(" separator="," close=")">
                #{itemId}
            </foreach>
            </script>
            """)
    List<Long> selectItemIdsWithSubmissionHistory(@Param("itemIds") List<Long> itemIds);

    /**
     * 每个企划取最近一次提交，需要窗口函数，LambdaQueryWrapper 无法表达。
     * 只输出工坊列表需要的提交人和时间，不加载完整提交记录。
     */
    @Select("""
            <script>
            SELECT latest.project_id AS id,
                   u.nickname AS last_submitter_username,
                   latest.created_at AS last_submitter_at
            FROM (
                SELECT project_id, submitter_id, created_at,
                       ROW_NUMBER() OVER (PARTITION BY project_id ORDER BY created_at DESC, id DESC) AS row_num
                FROM task_submission
                WHERE deleted_at IS NULL AND project_id IN
                <foreach collection="projectIds" item="projectId" open="(" separator="," close=")">
                    #{projectId}
                </foreach>
            ) latest
            LEFT JOIN `user` u ON u.id = latest.submitter_id AND u.deleted_at IS NULL
            WHERE latest.row_num = 1
            </script>
            """)
    List<ProjectLatestSubmissionBO> selectLatestForProjects(@Param("projectIds") List<Long> projectIds);

    /** 我的历史任务总数（按任务实例去重，五表关联定义在 TaskSubmissionMapper.xml） */
    long selectMySubmissionCount(@Param("params") MySubmissionSearchParamsBO params);

    /** 我的历史任务分页列表（按任务实例聚合并按最近一次提交时间排序，定义在 TaskSubmissionMapper.xml） */
    List<MySubmissionRowBO> selectMySubmissions(@Param("params") MySubmissionSearchParamsBO params,
                                                @Param("offset") int offset,
                                                @Param("size") int size);

    /** 开放面我的历史任务键集分页（按 (MAX(created_at), instance_id) 升序，支持 updatedSince 增量） */
    List<MySubmissionRowBO> selectMySubmissionsKeyset(@Param("params") MySubmissionSearchParamsBO params,
                                                      @Param("updatedSince") LocalDateTime updatedSince,
                                                      @Param("afterSubmittedAt") LocalDateTime afterSubmittedAt,
                                                      @Param("afterInstanceId") Long afterInstanceId,
                                                      @Param("limit") int limit);

    /** 批量查询当前用户在指定任务实例下的全部未删除提交记录（按版本号倒序） */
    default List<TaskSubmission> selectMySubmissionsByInstanceIds(Long userId, List<Long> instanceIds) {
        if (instanceIds == null || instanceIds.isEmpty()) {
            return List.of();
        }
        return selectList(new LambdaQueryWrapper<TaskSubmission>()
                .eq(TaskSubmission::getSubmitterId, userId)
                .in(TaskSubmission::getTaskInstanceId, instanceIds)
                .orderByDesc(TaskSubmission::getVersionNo)
                .orderByDesc(TaskSubmission::getId));
    }

    default List<TaskSubmission> selectSubmittedByInstanceIds(List<Long> instanceIds) {
        return selectList(new LambdaQueryWrapper<TaskSubmission>()
                .in(TaskSubmission::getTaskInstanceId, instanceIds)
                .eq(TaskSubmission::getStatus, TaskSubmissionStatus.SUBMITTED)
                .orderByDesc(TaskSubmission::getVersionNo)
                .orderByDesc(TaskSubmission::getId));
    }

    /** 批量查询指定任务实例的提交状态摘要（按版本号倒序，用于取每个实例最新提交） */
    default List<TaskSubmission> selectLatestStatusByInstanceIds(List<Long> instanceIds) {
        if (instanceIds == null || instanceIds.isEmpty()) {
            return List.of();
        }
        return selectList(new LambdaQueryWrapper<TaskSubmission>()
                .select(TaskSubmission::getTaskInstanceId,
                        TaskSubmission::getSubmitterId,
                        TaskSubmission::getVersionNo,
                        TaskSubmission::getStatus,
                        TaskSubmission::getReviewedAt,
                        TaskSubmission::getUpdatedAt,
                        TaskSubmission::getCreatedAt)
                .in(TaskSubmission::getTaskInstanceId, instanceIds)
                .orderByDesc(TaskSubmission::getVersionNo)
                .orderByDesc(TaskSubmission::getId));
    }

}
