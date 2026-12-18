package online.longlian.app.service.workflow.template.option;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.mapper.BaseTaskMapper;
import online.longlian.app.mapper.TaskTemplateMapper;
import online.longlian.app.mapper.TaskTemplateNodeMapper;
import online.longlian.app.pojo.bo.workflow.template.option.TaskTemplateOptionsParamsBO;
import online.longlian.app.pojo.entity.BaseTask;
import online.longlian.app.pojo.entity.TaskTemplate;
import online.longlian.app.pojo.entity.TaskTemplateNode;
import online.longlian.app.pojo.bo.workflow.template.option.TaskTemplateOptionNodeResultBO;
import online.longlian.app.pojo.bo.workflow.template.option.TaskTemplateOptionResultBO;
import online.longlian.common.enumeration.Status;
import online.longlian.common.enumeration.TaskTemplateScope;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TaskTemplateOptionService {

    private final TaskTemplateMapper taskTemplateMapper;
    private final TaskTemplateNodeMapper taskTemplateNodeMapper;
    private final BaseTaskMapper baseTaskMapper;

    public List<TaskTemplateOptionResultBO> listOptions(TaskTemplateOptionsParamsBO params) {
        List<TaskTemplate> orgTemplates = taskTemplateMapper.selectList(
                new LambdaQueryWrapper<TaskTemplate>()
                        .eq(TaskTemplate::getOrgId, params.getOrgId())
                        .eq(TaskTemplate::getScope, TaskTemplateScope.ORGANIZATION)
                        .eq(TaskTemplate::getStatus, Status.ENABLED));

        List<TaskTemplate> allTemplates = new ArrayList<>(orgTemplates);
        if (params.isIncludePersonal()) {
            List<TaskTemplate> personalTemplates = taskTemplateMapper.selectList(
                    new LambdaQueryWrapper<TaskTemplate>()
                            .eq(TaskTemplate::getOrgId, params.getOrgId())
                            .eq(TaskTemplate::getCreatorId, params.getUserId())
                            .eq(TaskTemplate::getScope, TaskTemplateScope.PERSONAL)
                            .eq(TaskTemplate::getStatus, Status.ENABLED));
            allTemplates.addAll(personalTemplates);
        }
        allTemplates.sort(Comparator.comparing(TaskTemplate::getCreatedAt).reversed());

        Map<Long, List<TaskTemplateNode>> nodesByTemplate = nodesByTemplate(allTemplates);
        Map<Long, BaseTask> baseTasks = baseTasks(nodesByTemplate);

        return allTemplates.stream()
                .map(template -> {
                    TaskTemplateOptionResultBO option = new TaskTemplateOptionResultBO();
                    option.setId(template.getId());
                    option.setName(template.getName());
                    option.setDescription(template.getDescription());
                    option.setNodes(toNodes(nodesByTemplate.getOrDefault(template.getId(), List.of()), baseTasks));
                    return option;
                })
                .toList();
    }

    private Map<Long, List<TaskTemplateNode>> nodesByTemplate(List<TaskTemplate> templates) {
        if (templates.isEmpty()) {
            return Map.of();
        }
        List<Long> templateIds = templates.stream().map(TaskTemplate::getId).toList();
        List<TaskTemplateNode> nodes = taskTemplateNodeMapper.selectList(
                new LambdaQueryWrapper<TaskTemplateNode>()
                        .in(TaskTemplateNode::getTaskTemplateId, templateIds)
                        .orderByAsc(TaskTemplateNode::getSort)
                        .orderByAsc(TaskTemplateNode::getParallelSort));
        Map<Long, List<TaskTemplateNode>> grouped = new HashMap<>();
        for (TaskTemplateNode node : nodes) {
            grouped.computeIfAbsent(node.getTaskTemplateId(), ignored -> new ArrayList<>()).add(node);
        }
        return grouped;
    }

    private Map<Long, BaseTask> baseTasks(Map<Long, List<TaskTemplateNode>> nodesByTemplate) {
        List<Long> baseTaskIds = nodesByTemplate.values().stream()
                .flatMap(List::stream)
                .map(TaskTemplateNode::getBaseTaskId)
                .filter(id -> id != null)
                .distinct()
                .toList();
        if (baseTaskIds.isEmpty()) {
            return Map.of();
        }
        return baseTaskMapper.selectBatchIds(baseTaskIds).stream()
                .collect(Collectors.toMap(BaseTask::getId, Function.identity()));
    }

    private List<TaskTemplateOptionNodeResultBO> toNodes(List<TaskTemplateNode> nodes, Map<Long, BaseTask> baseTasks) {
        List<TaskTemplateOptionNodeResultBO> result = new ArrayList<>();
        for (TaskTemplateNode node : nodes) {
            BaseTask baseTask = baseTasks.get(node.getBaseTaskId());
            TaskTemplateOptionNodeResultBO optionNode = new TaskTemplateOptionNodeResultBO();
            optionNode.setBaseTaskId(node.getBaseTaskId());
            optionNode.setBaseTaskName(baseTask == null ? null : baseTask.getName());
            optionNode.setBaseTaskStatus(baseTask == null ? null : baseTask.getStatus());
            optionNode.setSort(node.getSort());
            optionNode.setParallelSort(node.getParallelSort());
            result.add(optionNode);
        }
        return result;
    }
}
