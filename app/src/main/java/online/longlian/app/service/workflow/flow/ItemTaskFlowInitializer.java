package online.longlian.app.service.workflow.flow;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.BaseTaskMapper;
import online.longlian.app.mapper.ItemTaskFlowMapper;
import online.longlian.app.mapper.ItemTaskNodeMapper;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.mapper.TaskTemplateMapper;
import online.longlian.app.mapper.TaskTemplateNodeMapper;
import online.longlian.app.pojo.bo.workflow.item.ItemCreateParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemCreatedNodeResultBO;
import online.longlian.app.pojo.bo.workflow.item.ItemNodeCreateParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationBatchCreateParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationCreateBO;
import online.longlian.app.pojo.bo.project.workshop.ProjectWorkshopAddParamsBO;
import online.longlian.app.pojo.entity.BaseTask;
import online.longlian.app.pojo.entity.Item;
import online.longlian.app.pojo.entity.ItemTaskFlow;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.app.pojo.entity.TaskInstance;
import online.longlian.app.pojo.entity.TaskTemplate;
import online.longlian.app.pojo.entity.TaskTemplateNode;
import online.longlian.app.usecase.notification.InboxNotificationService;
import online.longlian.app.service.project.ProjectService;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.app.service.workflow.task.form.TaskFormService;
import online.longlian.common.enumeration.InboxNotificationKind;
import online.longlian.common.enumeration.Status;
import online.longlian.common.enumeration.TaskInstanceStatus;
import online.longlian.common.enumeration.TaskTemplateScope;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 项目工作流初始化器：校验模板、草稿步骤与原子任务，生成项目工作流、节点与初始任务实例，
 * 并将指定执行人加入企划工坊及发送分配通知。
 */
@Component
@RequiredArgsConstructor
public class ItemTaskFlowInitializer {

    private final ItemTaskFlowMapper itemTaskFlowMapper;
    private final ItemTaskNodeMapper itemTaskNodeMapper;
    private final TaskTemplateMapper taskTemplateMapper;
    private final TaskTemplateNodeMapper taskTemplateNodeMapper;
    private final BaseTaskMapper baseTaskMapper;
    private final TaskInstanceMapper taskInstanceMapper;
    private final Clock clock;
    private final ProjectService projectService;
    private final OrganizationMembershipService organizationMembershipService;
    private final InboxNotificationService inboxNotificationService;
    private final TaskFormService taskFormService;

    private record DraftNode(long baseTaskId, int sort, int parallelSort, String name, Long assigneeId) {
    }

    public List<ItemCreatedNodeResultBO> initializeForItem(ItemCreateParamsBO params, Function<LocalDateTime, Item> itemInserter) {
        TaskTemplate template = taskTemplateMapper.selectById(params.getTaskTemplateId());
        if (template == null || template.getStatus() != Status.ENABLED) {
            throw new AppException(ResultCode.PARAM_ERROR, "任务模板不存在或已禁用");
        }
        validateTemplateAccess(template, params.getOrgId(), params.getCreatorId(), params.isAllowPersonalTemplate());

        List<TaskTemplateNode> templateNodes = taskTemplateNodeMapper.selectList(
                new LambdaQueryWrapper<TaskTemplateNode>()
                        .eq(TaskTemplateNode::getTaskTemplateId, params.getTaskTemplateId())
                        .orderByAsc(TaskTemplateNode::getSort)
                        .orderByAsc(TaskTemplateNode::getParallelSort));
        if (params.getNodes() == null) {
            throw new AppException(ResultCode.PARAM_ERROR, "请至少添加一个任务节点");
        }
        return createFromDraft(params, template, templateNodes, itemInserter);
    }

    /**
     * 按用户提交的步骤创建。模板只提供来源和停用任务的保留额度。
     * 指定执行人的任务直接已接取，并入企划、站内信和邮件与事后分配相同。
     */
    private List<ItemCreatedNodeResultBO> createFromDraft(ItemCreateParamsBO params, TaskTemplate template,
                                                          List<TaskTemplateNode> templateNodes,
                                                          Function<LocalDateTime, Item> itemInserter) {
        List<DraftNode> nodes = normalizeDraft(params.getNodes());
        List<Long> baseTaskIds = nodes.stream().map(DraftNode::baseTaskId).distinct().sorted().toList();
        List<BaseTask> baseTasks = baseTaskMapper.selectList(new LambdaQueryWrapper<BaseTask>()
                .in(BaseTask::getId, baseTaskIds)
                .orderByAsc(BaseTask::getId)
                .last("FOR UPDATE"));
        if (baseTasks.size() != baseTaskIds.size()) {
            throw new AppException(ResultCode.PARAM_ERROR, "任务不存在");
        }
        Map<Long, BaseTask> baseTaskMap = baseTasks.stream()
                .collect(Collectors.toMap(BaseTask::getId, Function.identity()));
        requireDraftTasks(nodes, baseTaskMap, template, templateNodes);

        LinkedHashSet<Long> assigneeIds = new LinkedHashSet<>();
        for (DraftNode node : nodes) {
            if (node.assigneeId() != null) {
                assigneeIds.add(node.assigneeId());
            }
        }
        for (Long assigneeId : assigneeIds) {
            organizationMembershipService.requireAssignableMember(assigneeId, params.getOrgId());
        }

        LocalDateTime now = LocalDateTime.now(clock);
        Item item = itemInserter.apply(now);
        increaseTemplateRef(params.getTaskTemplateId(), now);
        ItemTaskFlow flow = insertFlow(params, template, item, now);

        List<NotificationCreateBO> notifications = new ArrayList<>();
        List<ItemCreatedNodeResultBO> createdNodes = new ArrayList<>(nodes.size());
        Set<Long> joined = new HashSet<>();
        for (DraftNode node : nodes) {
            BaseTask baseTask = baseTaskMap.get(node.baseTaskId());
            ItemTaskNode taskNode = ItemTaskNode.builder()
                    .itemTaskFlowId(flow.getId())
                    .itemId(item.getId())
                    .projectId(params.getProjectId())
                    .baseTaskId(node.baseTaskId())
                    .name(node.name() == null ? baseTask.getName() : node.name())
                    .metaSchema(baseTask.getMetaSchema())
                    .sort(node.sort())
                    .parallelSort(node.parallelSort())
                    .createdAt(now)
                    .updatedAt(now)
                    .build();
            itemTaskNodeMapper.insert(taskNode);

            boolean assigned = node.assigneeId() != null;
            TaskInstance instance = TaskInstance.builder()
                    .projectId(params.getProjectId())
                    .itemId(item.getId())
                    .itemTaskNodeId(taskNode.getId())
                    .taskFlowId(flow.getId())
                    .status(assigned ? TaskInstanceStatus.CLAIMED : TaskInstanceStatus.PENDING)
                    .assigneeId(node.assigneeId())
                    .claimedAt(assigned ? now : null)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();
            taskInstanceMapper.insert(instance);
            createdNodes.add(new ItemCreatedNodeResultBO(
                    taskNode.getId(),
                    instance.getId(),
                    taskNode.getBaseTaskId(),
                    taskNode.getName(),
                    taskFormService.parseFields(taskNode.getMetaSchema()),
                    taskNode.getSort(),
                    taskNode.getParallelSort(),
                    instance.getStatus(),
                    instance.getRevision() == null ? 0L : instance.getRevision(),
                    instance.getAssigneeId()));
            if (!assigned) {
                continue;
            }
            if (joined.add(node.assigneeId())) {
                projectService.addToWorkshop(ProjectWorkshopAddParamsBO.builder()
                        .projectId(params.getProjectId())
                        .userId(node.assigneeId())
                        .orgId(params.getOrgId())
                        .build());
            }
            if (!Objects.equals(node.assigneeId(), params.getCreatorId())) {
                notifications.add(NotificationCreateBO.builder()
                        .recipientUserId(node.assigneeId())
                        .kind(InboxNotificationKind.TASK_ASSIGNED)
                        .sourceId(instance.getId())
                        .triggerId(IdWorker.getId())
                        .createdAt(now)
                        .build());
            }
        }
        if (!notifications.isEmpty()) {
            inboxNotificationService.createBatch(
                    new NotificationBatchCreateParamsBO(params.getOrgId(), params.getCreatorId(), notifications));
        }
        return createdNodes;
    }

    /**
     * 启用任务可以新加。停用任务只能保留模板里已经有的份数，不能再追加。
     */
    private void requireDraftTasks(List<DraftNode> nodes, Map<Long, BaseTask> baseTaskMap,
                                   TaskTemplate template, List<TaskTemplateNode> templateNodes) {
        Map<Long, Integer> allowedDisabled = new HashMap<>();
        for (TaskTemplateNode templateNode : templateNodes) {
            if (templateNode.getBaseTaskId() != null) {
                allowedDisabled.merge(templateNode.getBaseTaskId(), 1, Integer::sum);
            }
        }
        Map<Long, Integer> submitted = new HashMap<>();
        for (DraftNode node : nodes) {
            submitted.merge(node.baseTaskId(), 1, Integer::sum);
        }
        for (Map.Entry<Long, Integer> entry : submitted.entrySet()) {
            BaseTask task = baseTaskMap.get(entry.getKey());
            if (!Objects.equals(task.getOrgId(), template.getOrgId())) {
                throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "无权引用该任务");
            }
            if (task.getStatus() == Status.ENABLED) {
                continue;
            }
            int kept = allowedDisabled.getOrDefault(entry.getKey(), 0);
            if (task.getStatus() != Status.DISABLED || entry.getValue() > kept) {
                throw new AppException(ResultCode.PARAM_ERROR, "任务不存在或已禁用");
            }
        }
    }

    private void increaseTemplateRef(Long taskTemplateId, LocalDateTime now) {
        taskTemplateMapper.update(null,
                new LambdaUpdateWrapper<TaskTemplate>()
                        .eq(TaskTemplate::getId, taskTemplateId)
                        .setSql("ref_count = ref_count + 1")
                        .set(TaskTemplate::getUpdatedAt, now));
    }

    private ItemTaskFlow insertFlow(ItemCreateParamsBO params, TaskTemplate template, Item item, LocalDateTime now) {
        ItemTaskFlow flow = ItemTaskFlow.builder()
                .itemId(item.getId())
                .projectId(params.getProjectId())
                .taskTemplateId(params.getTaskTemplateId())
                .name(template.getName())
                .description(template.getDescription())
                .createdAt(now)
                .updatedAt(now)
                .build();
        itemTaskFlowMapper.insert(flow);
        return flow;
    }

    /**
     * 编号规则与项目工作流保存相同：先按阶段和组内顺序排，再压掉空档。
     */
    private static List<DraftNode> normalizeDraft(List<ItemNodeCreateParamsBO> input) {
        if (input.isEmpty()) {
            throw new AppException(ResultCode.PARAM_ERROR, "请至少添加一个任务节点");
        }
        List<ItemNodeCreateParamsBO> ordered = new ArrayList<>(input);
        ordered.sort(Comparator.comparingInt(ItemNodeCreateParamsBO::getSort)
                .thenComparingInt(ItemNodeCreateParamsBO::getParallelSort));
        Map<Integer, Integer> sortMap = new LinkedHashMap<>();
        for (ItemNodeCreateParamsBO node : ordered) {
            if (node.getSort() == null || node.getParallelSort() == null
                    || node.getBaseTaskId() == null
                    || node.getSort() < 1 || node.getParallelSort() < 1) {
                throw new AppException(ResultCode.PARAM_ERROR, "流程位置无效");
            }
            sortMap.computeIfAbsent(node.getSort(), ignored -> sortMap.size() + 1);
        }
        Map<Integer, Integer> parallelCursor = new LinkedHashMap<>();
        List<DraftNode> normalized = new ArrayList<>();
        for (ItemNodeCreateParamsBO node : ordered) {
            int sort = sortMap.get(node.getSort());
            int parallelSort = parallelCursor.merge(sort, 1, Integer::sum);
            normalized.add(new DraftNode(node.getBaseTaskId(), sort, parallelSort,
                    blankDraftName(node.getName()), node.getAssigneeId()));
        }
        return normalized;
    }

    private static String blankDraftName(String name) {
        if (name == null) {
            return null;
        }
        String trimmed = name.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > 100) {
            throw new AppException(ResultCode.PARAM_ERROR, "节点名称不能超过 100 个字符");
        }
        return trimmed;
    }

    /**
     * 与可选模板列表规则一致：组织模板须属当前组织；个人模板在允许个人模板的场景下须为操作人本人创建。
     */
    private void validateTemplateAccess(TaskTemplate template, Long orgId, Long creatorId,
                                        boolean allowPersonalTemplate) {
        if (template.getScope() == TaskTemplateScope.ORGANIZATION) {
            if (!orgId.equals(template.getOrgId())) {
                throw new AppException(ResultCode.PARAM_ERROR, "任务模板不属于当前组织");
            }
            return;
        }
        if (!allowPersonalTemplate) {
            throw new AppException(ResultCode.PARAM_ERROR, "任务模板不存在或已禁用");
        }
        if (template.getScope() == TaskTemplateScope.PERSONAL) {
            if (!creatorId.equals(template.getCreatorId())) {
                throw new AppException(ResultCode.PARAM_ERROR, "无权使用他人个人模板");
            }
            return;
        }
        throw new AppException(ResultCode.PARAM_ERROR, "任务模板作用域无效");
    }
}
