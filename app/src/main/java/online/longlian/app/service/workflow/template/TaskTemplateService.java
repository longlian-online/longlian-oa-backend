package online.longlian.app.service.workflow.template;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.TaskTemplateMapper;
import online.longlian.app.mapper.TaskTemplateNodeMapper;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.workflow.template.TaskTemplateChangeStatusParamsBO;
import online.longlian.app.pojo.bo.workflow.template.TaskTemplateCreateParamsBO;
import online.longlian.app.pojo.bo.workflow.template.TaskTemplateDetailResultBO;
import online.longlian.app.pojo.bo.workflow.template.TaskTemplateListParamsBO;
import online.longlian.app.pojo.bo.workflow.template.TaskTemplateListResultBO;
import online.longlian.app.pojo.bo.workflow.template.TaskTemplateNodeCreateParamsBO;
import online.longlian.app.pojo.bo.workflow.template.TaskTemplatePresetSummaryResultBO;
import online.longlian.app.pojo.bo.workflow.template.TaskTemplateUpdateParamsBO;
import online.longlian.app.pojo.entity.TaskTemplate;
import online.longlian.app.pojo.entity.TaskTemplateNode;
import online.longlian.common.enumeration.Status;
import online.longlian.common.enumeration.TaskTemplateScope;
import online.longlian.app.service.workflow.basetask.BaseTaskService;
import online.longlian.app.infra.lock.LockService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class TaskTemplateService {

    private final TaskTemplateMapper taskTemplateMapper;
    private final BaseTaskService baseTaskService;
    private final TaskTemplateNodeMapper taskTemplateNodeMapper;
    private final Clock clock;
    private final TaskTemplateQueryBuilder taskTemplateQueryBuilder;
    private final TaskTemplateAssembler taskTemplateAssembler;
    private final TaskTemplateHandler taskTemplateHandler;
    private final LockService lockService;

    public PageResultBO<TaskTemplateListResultBO> listTaskTemplates(TaskTemplateListParamsBO params) {
        Page<TaskTemplate> page = new Page<>(params.getPage().getPageNum(), params.getPage().getPageSize());
        Page<TaskTemplate> templatePage = taskTemplateMapper.selectPage(page, taskTemplateQueryBuilder.buildListQuery(params));
        List<TaskTemplate> templates = templatePage.getRecords();
        if (templates.isEmpty()) {
            return new PageResultBO<>(Collections.emptyList(), templatePage.getTotal());
        }
        return new PageResultBO<>(taskTemplateAssembler.assembleList(templates), templatePage.getTotal());
    }

    public TaskTemplateDetailResultBO getTaskTemplateDetail(Long templateId, Long orgId) {
        TaskTemplate template = validateAndGetTemplate(templateId, orgId);
        return taskTemplateAssembler.assembleDetail(template);
    }

    public TaskTemplatePresetSummaryResultBO findEnabledPresetTemplate(Long templateId, Long orgId, Long viewerUserId) {
        return findEnabledPresetTemplate(templateId, orgId, viewerUserId, true);
    }

    public TaskTemplatePresetSummaryResultBO findEnabledPresetTemplate(Long templateId, Long orgId, Long viewerUserId,
                                                                       boolean allowPersonalTemplate) {
        if (templateId == null || templateId <= 0) {
            return null;
        }
        TaskTemplate template = taskTemplateMapper.selectById(templateId);
        if (template == null || !Objects.equals(template.getOrgId(), orgId) || template.getStatus() != Status.ENABLED) {
            return null;
        }
        if (!allowPersonalTemplate && template.getScope() != TaskTemplateScope.ORGANIZATION) {
            return null;
        }
        boolean usableByViewer = template.getScope() == TaskTemplateScope.ORGANIZATION
                || (template.getScope() == TaskTemplateScope.PERSONAL
                && Objects.equals(template.getCreatorId(), viewerUserId));
        return new TaskTemplatePresetSummaryResultBO(template.getId(), template.getName(), usableByViewer);
    }

    public void requireAssignablePresetTemplate(Long templateId, Long orgId, Long operatorId, Long currentBoundTemplateId) {
        requireAssignablePresetTemplate(templateId, orgId, operatorId, currentBoundTemplateId, true);
    }

    public void requireAssignablePresetTemplate(Long templateId, Long orgId, Long operatorId,
                                                Long currentBoundTemplateId, boolean allowPersonalTemplate) {
        if (templateId == null) {
            return;
        }
        TaskTemplate template = taskTemplateMapper.selectById(templateId);
        if (template == null || template.getStatus() != Status.ENABLED) {
            throw new AppException(ResultCode.PARAM_ERROR, "任务模板不存在或已禁用");
        }
        if (!Objects.equals(template.getOrgId(), orgId)) {
            throw new AppException(ResultCode.PARAM_ERROR, "任务模板不属于当前组织");
        }
        if (template.getScope() == TaskTemplateScope.ORGANIZATION) {
            return;
        }
        if (!allowPersonalTemplate) {
            throw new AppException(ResultCode.PARAM_ERROR, "任务模板不存在或已禁用");
        }
        if (template.getScope() == TaskTemplateScope.PERSONAL) {
            if (Objects.equals(template.getCreatorId(), operatorId)
                    || Objects.equals(templateId, currentBoundTemplateId)) {
                return;
            }
            throw new AppException(ResultCode.PARAM_ERROR, "无权使用他人个人模板");
        }
        throw new AppException(ResultCode.PARAM_ERROR, "任务模板作用域无效");
    }

    @Transactional(rollbackFor = Exception.class)
    public void createTaskTemplate(TaskTemplateCreateParamsBO params) {
        LocalDateTime now = LocalDateTime.now(clock);
        TaskTemplate template = TaskTemplate.builder()
                .orgId(params.getOrgId())
                .name(params.getName())
                .description(params.getDescription())
                .status(Status.ENABLED)
                .scope(TaskTemplateScope.ORGANIZATION)
                .refCount(0)
                .creatorId(params.getCreatorId())
                .createdAt(now)
                .updatedAt(now)
                .build();
        taskTemplateMapper.insert(template);
        baseTaskService.lockBaseTasks(params.getOrgId(), params.getNodes().stream().map(TaskTemplateNodeCreateParamsBO::getBaseTaskId).toList());

        List<TaskTemplateNode> nodes = params.getNodes().stream()
                .map(node -> buildNode(template.getId(), node, now))
                .toList();
        for (TaskTemplateNode node : nodes) {
            taskTemplateNodeMapper.insert(node);
        }
    }

    public void updateTaskTemplate(TaskTemplateUpdateParamsBO params) {
        String lockKey = "org:template:edit:" + params.getTemplateId();
        try (LockService.Lock lock = lockService.tryAcquireOrThrow(lockKey, 0, 5, TimeUnit.SECONDS)) {
            taskTemplateHandler.updateTaskTemplate(params);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void changeTaskTemplateStatus(TaskTemplateChangeStatusParamsBO params) {
        TaskTemplate template = taskTemplateMapper.selectById(params.getTemplateId());
        if (template == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "任务模板不存在");
        }
        if (!template.getOrgId().equals(params.getOrgId())) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "无权操作该任务模板");
        }
        taskTemplateMapper.update(null,
                new LambdaUpdateWrapper<TaskTemplate>()
                        .eq(TaskTemplate::getId, template.getId())
                        .ne(TaskTemplate::getStatus, params.getStatus())
                        .set(TaskTemplate::getStatus, params.getStatus())
        );
    }

    private TaskTemplateNode buildNode(Long templateId, TaskTemplateNodeCreateParamsBO node, LocalDateTime now) {
        return TaskTemplateNode.builder()
                .taskTemplateId(templateId)
                .baseTaskId(node.getBaseTaskId())
                .sort(node.getSort())
                .parallelSort(node.getParallelSort())
                .createdAt(now)
                .updatedAt(now)
                .build();
    }

    private TaskTemplate validateAndGetTemplate(Long templateId, Long orgId) {
        TaskTemplate template = taskTemplateMapper.selectById(templateId);
        if (template == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "任务模板不存在");
        }
        if (!template.getOrgId().equals(orgId)) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "无权操作该任务模板");
        }
        if (template.getStatus() == Status.DISABLED) {
            throw new AppException(ResultCode.OPERATION_FAIL, "任务模板已被禁用");
        }
        return template;
    }
}
