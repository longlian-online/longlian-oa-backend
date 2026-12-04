package online.longlian.app.service.workflow.task;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.ItemMapper;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.mapper.TaskSubmissionMapper;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.service.workflow.task.stage.SlotLabels;
import online.longlian.common.enumeration.Status;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

/**
 * 任务实例跨入口只读支撑：统一组织可见性校验、任务元信息加载与提交版本号回查，
 * 避免 open 等外部入口绕过任务域直接拼接多张 Mapper。
 */
@Component
@RequiredArgsConstructor
public class TaskInstanceReadSupport {

    private final TaskInstanceMapper taskInstanceMapper;
    private final TaskSubmissionMapper taskSubmissionMapper;
    private final ItemMapper itemMapper;
    private final ProjectMapper projectMapper;

    public record TaskMetadata(
            TaskInstance instance,
            String itemTitle,
            String projectTitle,
            SlotLabels.Position slot,
            long submissionCount
    ) {
    }

    /**
     * 组织归属只读校验：不存在、已删除、跨组织或企划不可用统一 NOT_FOUND，不泄露存在性。
     */
    public TaskInstance requireOrgVisibleInstance(Long instanceId, Long orgId) {
        TaskInstance instance = taskInstanceMapper.selectById(instanceId);
        if (instance == null || instance.getDeletedAt() != null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "任务不存在");
        }
        Item item = itemMapper.selectById(instance.getItemId());
        if (item == null || item.getDeletedAt() != null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "任务不存在");
        }
        Project project = projectMapper.selectById(item.getProjectId());
        if (project == null || project.getDeletedAt() != null
                || !Objects.equals(project.getOrgId(), orgId)
                || project.getResourceStatus() != Status.ENABLED) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "任务不存在");
        }
        return instance;
    }

    public TaskMetadata loadTaskMetadata(Long instanceId) {
        TaskInstance instance = taskInstanceMapper.selectById(instanceId);
        Item item = itemMapper.selectById(instance.getItemId());
        Project project = projectMapper.selectById(instance.getProjectId());
        SlotLabels.Position slot = SlotLabels.of(
                instance.getItemTaskNodeId(),
                taskInstanceMapper.selectItemStageNodeStatuses(List.of(instance.getItemId())));
        long submissionCount = taskSubmissionMapper.countByTaskInstanceId(instanceId);
        return new TaskMetadata(
                instance,
                item == null ? null : item.getTitle(),
                project == null ? null : project.getTitle(),
                slot,
                submissionCount);
    }

    /**
     * 在提交完成后锁定回查最新版本号，穿透当前事务 RR 快照，确保幂等快照拿到最新已提交版本。
     */
    public int requireLatestSubmissionVersionNoForUpdate(Long instanceId) {
        Integer versionNo = taskSubmissionMapper.selectLatestVersionNoForUpdate(instanceId);
        if (versionNo == null) {
            throw new AppException(ResultCode.FAIL, "提交记录缺失");
        }
        return versionNo;
    }
}
