package online.longlian.app.service.workflow.flow;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.ItemMapper;
import online.longlian.app.mapper.ItemTaskFlowMapper;
import online.longlian.app.mapper.ItemTaskNodeMapper;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.mapper.TaskSubmissionMapper;
import online.longlian.app.pojo.bo.workflow.flow.ItemTaskFlowUpdateParamsBO;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.TaskSubmission;
import online.longlian.app.pojo.entity.ItemTaskFlow;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.pojo.bo.common.UserSummaryBO;
import online.longlian.app.pojo.bo.workflow.flow.ItemTaskFlowResultBO;
import online.longlian.app.service.user.UserSummaryResolver;
import online.longlian.app.service.workflow.item.ItemService;
import online.longlian.common.enumeration.Status;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ItemTaskFlowService {

    private final ItemMapper itemMapper;
    private final ItemTaskFlowMapper itemTaskFlowMapper;
    private final ItemTaskNodeMapper itemTaskNodeMapper;
    private final TaskInstanceMapper taskInstanceMapper;
    private final TaskSubmissionMapper taskSubmissionMapper;
    private final ItemTaskFlowAssembler itemTaskFlowAssembler;
    private final ProjectMapper projectMapper;
    private final ItemTaskFlowEditor itemTaskFlowEditor;
    private final ItemService itemService;
    private final UserSummaryResolver userSummaryResolver;

    public ItemTaskFlowResultBO getItemTaskFlow(Long itemId, Long orgId) {
        Item item = itemMapper.selectById(itemId);
        if (item == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "项目不存在");
        }

        Project project = projectMapper.selectById(item.getProjectId());
        if (project == null || !project.getOrgId().equals(orgId)
                || project.getResourceStatus() != Status.ENABLED) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "项目不存在");
        }

        ItemTaskFlow flow = itemTaskFlowMapper.selectOne(
                new LambdaQueryWrapper<ItemTaskFlow>()
                        .eq(ItemTaskFlow::getItemId, itemId)
                        .last("LIMIT 1"));
        if (flow == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "项目任务流不存在");
        }

        List<ItemTaskNode> nodes = itemTaskNodeMapper.selectList(
                new LambdaQueryWrapper<ItemTaskNode>()
                        .eq(ItemTaskNode::getItemTaskFlowId, flow.getId())
                        .orderByAsc(ItemTaskNode::getSort)
                        .orderByAsc(ItemTaskNode::getParallelSort));

        List<Long> nodeIds = nodes.stream().map(ItemTaskNode::getId).toList();
        List<TaskInstance> instances = nodeIds.isEmpty()
                ? Collections.emptyList()
                : taskInstanceMapper.selectList(
                        new LambdaQueryWrapper<TaskInstance>()
                                .in(TaskInstance::getItemTaskNodeId, nodeIds));
        Set<Long> submittedInstanceIds = instances.isEmpty()
                ? Set.of()
                : taskSubmissionMapper.selectList(new LambdaQueryWrapper<TaskSubmission>()
                                .select(TaskSubmission::getTaskInstanceId)
                                .in(TaskSubmission::getTaskInstanceId,
                                        instances.stream().map(TaskInstance::getId).toList()))
                        .stream()
                        .map(TaskSubmission::getTaskInstanceId)
                        .collect(Collectors.toSet());

        List<Long> assigneeIds = instances.stream()
                .map(TaskInstance::getAssigneeId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, UserSummaryBO> assignees = userSummaryResolver.resolveByIds(assigneeIds);

        return ItemTaskFlowResultBO.builder()
                .itemId(item.getId())
                .itemTitle(item.getTitle())
                .projectId(project.getId())
                .projectTitle(project.getTitle())
                .status(item.getStatus())
                .completedAt(item.getCompletedAt())
                .name(flow.getName())
                .description(flow.getDescription())
                .hasSubmissionRecord(itemService.hasSubmissionRecord(itemId))
                .nodes(itemTaskFlowAssembler.assembleNodes(nodes, instances, submittedInstanceIds, assignees))
                .build();
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateItemTaskFlow(ItemTaskFlowUpdateParamsBO params) {
        itemTaskFlowEditor.update(params);
    }
}
