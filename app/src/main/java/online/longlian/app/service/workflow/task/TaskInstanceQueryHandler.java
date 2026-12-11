package online.longlian.app.service.workflow.task;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.ItemMapper;
import online.longlian.app.mapper.ItemTaskNodeMapper;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.mapper.TaskSubmissionMapper;
import online.longlian.app.pojo.bo.project.ProjectAttachmentDownloadResultBO;
import online.longlian.app.pojo.bo.workflow.task.ItemTaskInstanceResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceCapabilitiesBO;
import online.longlian.app.pojo.bo.workflow.task.TaskAttachmentDownloadParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskHandoverNoteResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceDetailParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceDetailResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceListParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceOperateParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskSubmissionVersionResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskSubmissionVersionsParamsBO;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.pojo.entity.TaskSubmission;
import online.longlian.app.service.project.PlanningAccessPolicy;
import online.longlian.common.enumeration.Status;
import online.longlian.common.enumeration.TaskSubmissionStatus;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 任务实例只读查询处理：列表、详情、提交历史与附件下载。
 */
@Component
@RequiredArgsConstructor
class TaskInstanceQueryHandler {

    private final TaskInstanceMapper taskInstanceMapper;
    private final TaskSubmissionMapper taskSubmissionMapper;
    private final ItemMapper itemMapper;
    private final ProjectMapper projectMapper;
    private final ItemTaskNodeMapper itemTaskNodeMapper;
    private final TaskInstanceAssembler taskInstanceAssembler;
    private final PlanningAccessPolicy planningAccessPolicy;

    public List<ItemTaskInstanceResultBO> listItemTaskInstances(TaskInstanceListParamsBO params) {
        Item item = itemMapper.selectById(params.getItemId());
        if (item == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "项目不存在");
        }

        Project project = projectMapper.selectById(item.getProjectId());
        if (project == null || !project.getOrgId().equals(params.getOrgId())
                || project.getResourceStatus() != Status.ENABLED) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "项目不存在");
        }

        List<TaskInstance> instances = taskInstanceMapper.selectList(
                new LambdaQueryWrapper<TaskInstance>()
                        .eq(TaskInstance::getItemId, params.getItemId())
                        .orderByAsc(TaskInstance::getCreatedAt));

        if (instances.isEmpty()) {
            return Collections.emptyList();
        }

        List<ItemTaskNode> nodes = itemTaskNodeMapper.selectByItemIdOrdered(params.getItemId());
        Map<Long, ItemTaskNode> nodeMap = nodes.stream()
                .collect(Collectors.toMap(ItemTaskNode::getId, Function.identity(), (a, b) -> a));

        boolean canManage = planningAccessPolicy.isManager(project, params.getUserId());
        Map<Long, TaskInstanceCapabilitiesBO> capabilitiesMap = TaskCapabilityEvaluator.evaluateAll(
                nodes, instances, params.getUserId(), canManage);

        return taskInstanceAssembler.assembleInstances(instances, nodeMap, capabilitiesMap);
    }

    public TaskInstanceDetailResultBO getTaskInstanceDetail(TaskInstanceDetailParamsBO params) {
        TaskInstance instance = requireVisibleInstance(params.getInstanceId(), params.getOrgId());

        TaskSubmission submission = taskSubmissionMapper.selectOne(
                new LambdaQueryWrapper<TaskSubmission>()
                        .eq(TaskSubmission::getTaskInstanceId, params.getInstanceId())
                        .eq(TaskSubmission::getStatus, TaskSubmissionStatus.SUBMITTED)
                        .orderByDesc(TaskSubmission::getCreatedAt)
                        .last("LIMIT 1"));

        ItemTaskNode node = itemTaskNodeMapper.selectById(instance.getItemTaskNodeId());
        if (node == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "任务节点不存在");
        }
        TaskInstanceDetailResultBO detail = taskInstanceAssembler.assembleDetail(
                instance, node, submission, params.getOrgId());
        if (params.getUserId() != null && Objects.equals(instance.getAssigneeId(), params.getUserId())) {
            detail.setDraft(taskInstanceAssembler.assembleDraft(node, instance, params.getOrgId()));
        }
        return detail;
    }

    public ProjectAttachmentDownloadResultBO getTaskAttachmentDownload(TaskAttachmentDownloadParamsBO params) {
        TaskInstance instance = requireVisibleInstance(params.getInstanceId(), params.getOrgId());
        return taskInstanceAssembler.downloadAttachment(instance.getId(), params.getOrgId(), params.getFileId());
    }

    public List<TaskSubmissionVersionResultBO> listSubmissionVersions(TaskSubmissionVersionsParamsBO params) {
        TaskInstance instance = requireVisibleInstance(params.getInstanceId(), params.getOrgId());

        ItemTaskNode node = itemTaskNodeMapper.selectById(instance.getItemTaskNodeId());
        if (node == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "任务节点不存在");
        }

        List<TaskSubmission> submissions = taskSubmissionMapper.selectList(
                new LambdaQueryWrapper<TaskSubmission>()
                        .eq(TaskSubmission::getTaskInstanceId, params.getInstanceId())
                        .orderByDesc(TaskSubmission::getVersionNo));

        return taskInstanceAssembler.assembleSubmissionVersions(instance, node, submissions, params.getOrgId());
    }

    public List<TaskHandoverNoteResultBO> listPreviousStageHandoverNotes(TaskInstanceOperateParamsBO params) {
        TaskInstance instance = requireVisibleInstance(params.getInstanceId(), params.getOrgId());
        List<ItemTaskNode> allNodes = itemTaskNodeMapper.selectByItemIdOrdered(instance.getItemId());
        ItemTaskNode currentNode = allNodes.stream()
                .filter(node -> Objects.equals(node.getId(), instance.getItemTaskNodeId()))
                .findFirst()
                .orElseThrow(() -> new AppException(ResultCode.DATA_NOT_EXIT, "任务节点不存在"));
        Integer previousSort = allNodes.stream()
                .map(ItemTaskNode::getSort)
                .filter(sort -> sort != null && currentNode.getSort() != null && sort < currentNode.getSort())
                .max(Integer::compareTo)
                .orElse(null);
        if (previousSort == null) {
            return Collections.emptyList();
        }
        List<ItemTaskNode> previousStageNodes = allNodes.stream()
                .filter(node -> Objects.equals(node.getSort(), previousSort))
                .toList();
        List<Long> previousNodeIds = previousStageNodes.stream().map(ItemTaskNode::getId).toList();
        List<TaskInstance> previousInstances = taskInstanceMapper.selectByItemAndNodeIds(
                instance.getItemId(), previousNodeIds);
        if (previousInstances.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> previousInstanceIds = previousInstances.stream().map(TaskInstance::getId).toList();
        List<TaskSubmission> submittedRecords = taskSubmissionMapper.selectSubmittedByInstanceIds(previousInstanceIds);
        return taskInstanceAssembler.assembleHandoverNotes(previousStageNodes, previousInstances, submittedRecords);
    }

    TaskInstance requireVisibleInstance(Long instanceId, Long orgId) {
        TaskInstance instance = taskInstanceMapper.selectById(instanceId);
        if (instance == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "任务实例不存在");
        }
        Item item = itemMapper.selectById(instance.getItemId());
        Project project = item != null ? projectMapper.selectById(item.getProjectId()) : null;
        if (project == null || !project.getOrgId().equals(orgId)
                || project.getResourceStatus() != Status.ENABLED) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "任务实例不存在");
        }
        return instance;
    }
}
