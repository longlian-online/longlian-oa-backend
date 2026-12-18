package online.longlian.app.service.workflow.basetask;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.BaseTaskMapper;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.mapper.ItemTaskNodeMapper;
import online.longlian.app.mapper.TaskTemplateNodeMapper;
import online.longlian.app.pojo.bo.workflow.basetask.BaseTaskChangeStatusParamsBO;
import online.longlian.app.pojo.bo.workflow.basetask.BaseTaskCreateParamsBO;
import online.longlian.app.pojo.bo.workflow.basetask.BaseTaskDeleteParamsBO;
import online.longlian.app.pojo.bo.workflow.basetask.BaseTaskListParamsBO;
import online.longlian.app.pojo.bo.workflow.basetask.BaseTaskListResultBO;
import online.longlian.app.pojo.bo.workflow.basetask.BaseTaskUpdateParamsBO;
import online.longlian.app.pojo.entity.BaseTask;
import online.longlian.app.pojo.entity.ItemTaskNode;
import online.longlian.app.pojo.entity.TaskTemplateNode;
import online.longlian.app.service.workflow.task.form.TaskFormService;
import online.longlian.common.enumeration.Status;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import online.longlian.app.pojo.bo.workflow.basetask.BaseTaskDeletedEvent;
import online.longlian.app.pojo.bo.workflow.basetask.BaseTaskOptionResultBO;
import online.longlian.app.pojo.bo.workflow.basetask.PlazaTaskTypeOptionResultBO;
import org.springframework.context.ApplicationEventPublisher;

@Service
@RequiredArgsConstructor
public class BaseTaskService {

    private static final Set<String> COLORS = Set.of(
            "blue", "green", "amber", "rose", "violet", "cyan", "orange", "indigo");

    private final BaseTaskMapper baseTaskMapper;
    private final TaskTemplateNodeMapper taskTemplateNodeMapper;
    private final ItemTaskNodeMapper itemTaskNodeMapper;
    private final Clock clock;
    private final BaseTaskQueryBuilder baseTaskQueryBuilder;
    private final BaseTaskAssembler baseTaskAssembler;
    private final TaskFormService taskFormService;
    private final ApplicationEventPublisher eventPublisher;

    public List<PlazaTaskTypeOptionResultBO> listPlazaTaskTypes(Long orgId) {
        return baseTaskMapper.selectPlazaTaskTypes(orgId);
    }

    public Map<Long, BaseTaskOptionResultBO> findEnabledByIds(Long orgId, Collection<Long> taskIds) {
        if (taskIds == null || taskIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return baseTaskMapper.listEnabledByOrgAndIds(orgId, taskIds).stream()
                .map(task -> new BaseTaskOptionResultBO(
                        task.getId(), task.getName(), task.getIcon(), task.getColor(), task.getDescription(), task.getStatus()))
                .collect(Collectors.toMap(BaseTaskOptionResultBO::id, Function.identity()));
    }

    public List<BaseTaskOptionResultBO> listEnabledOptions(Long orgId) {
        return baseTaskMapper.selectList(new LambdaQueryWrapper<BaseTask>()
                        .eq(BaseTask::getOrgId, orgId)
                        .eq(BaseTask::getStatus, Status.ENABLED)
                        .orderByAsc(BaseTask::getName)
                        .orderByAsc(BaseTask::getId))
                .stream()
                .map(task -> new BaseTaskOptionResultBO(
                        task.getId(), task.getName(), task.getIcon(), task.getColor(), task.getDescription(), task.getStatus()))
                .toList();
    }

    public List<BaseTaskOptionResultBO> listEnabledOptionsWithFields(Long orgId) {
        return baseTaskMapper.selectList(new LambdaQueryWrapper<BaseTask>()
                        .eq(BaseTask::getOrgId, orgId)
                        .eq(BaseTask::getStatus, Status.ENABLED)
                        .orderByAsc(BaseTask::getName)
                        .orderByAsc(BaseTask::getId))
                .stream()
                .map(task -> new BaseTaskOptionResultBO(
                        task.getId(), task.getName(), task.getIcon(), task.getColor(), task.getDescription(), task.getStatus(),
                        org.springframework.util.StringUtils.hasText(task.getMetaSchema())
                                ? taskFormService.parseFields(task.getMetaSchema())
                                : List.of()))
                .toList();
    }

    public PageResultBO<BaseTaskListResultBO> listBaseTasks(BaseTaskListParamsBO params) {
        Page<BaseTask> page = new Page<>(params.getPage().getPageNum(), params.getPage().getPageSize());
        LambdaQueryWrapper<BaseTask> queryWrapper = baseTaskQueryBuilder.buildListQuery(params);
        Page<BaseTask> taskPage = baseTaskMapper.selectPage(page, queryWrapper);
        List<BaseTask> tasks = taskPage.getRecords();
        if (tasks.isEmpty()) {
            return new PageResultBO<>(Collections.emptyList(), taskPage.getTotal());
        }
        return new PageResultBO<>(baseTaskAssembler.assembleBaseTaskList(tasks), taskPage.getTotal());
    }

    @Transactional(rollbackFor = Exception.class)
    public void createBaseTask(BaseTaskCreateParamsBO params) {
        LocalDateTime now = LocalDateTime.now(clock);
        BaseTask task = BaseTask.builder()
                .orgId(params.getOrgId())
                .name(params.getName())
                .description(params.getDescription())
                .icon(params.getIcon())
                .color(normalizeColor(params.getColor()))
                .metaSchema(taskFormService.serializeFields(params.getSubmitFields()))
                .status(Status.ENABLED)
                .creatorId(params.getCreatorId())
                .createdAt(now)
                .updatedAt(now)
                .build();
        baseTaskMapper.insert(task);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteBaseTask(BaseTaskDeleteParamsBO params) {
        BaseTask task = baseTaskMapper.selectOne(new LambdaQueryWrapper<BaseTask>()
                .eq(BaseTask::getId, params.getTaskId())
                .last("FOR UPDATE"));
        if (task == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "任务不存在");
        }
        if (!task.getOrgId().equals(params.getOrgId())) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "无权操作该任务");
        }
        boolean referenced = taskTemplateNodeMapper.selectCount(new LambdaQueryWrapper<TaskTemplateNode>()
                .eq(TaskTemplateNode::getBaseTaskId, params.getTaskId())) > 0
                || itemTaskNodeMapper.selectCount(new LambdaQueryWrapper<ItemTaskNode>()
                .eq(ItemTaskNode::getBaseTaskId, params.getTaskId())) > 0;
        if (referenced) {
            throw new AppException(ResultCode.PARAM_ERROR, "该任务已被任务模板或项目任务节点引用，请改为禁用");
        }
        baseTaskMapper.deleteById(params.getTaskId());
        eventPublisher.publishEvent(new BaseTaskDeletedEvent(params.getTaskId()));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void lockBaseTasks(Long orgId, List<Long> baseTaskIds) {
        List<Long> orderedIds = baseTaskIds.stream().filter(id -> id != null).distinct().sorted().toList();
        if (orderedIds.isEmpty()) {
            return;
        }
        List<BaseTask> tasks = baseTaskMapper.selectList(new LambdaQueryWrapper<BaseTask>()
                .in(BaseTask::getId, orderedIds)
                .orderByAsc(BaseTask::getId)
                .last("FOR UPDATE"));
        if (tasks.size() != orderedIds.size()
                || tasks.stream().anyMatch(task -> task.getStatus() != Status.ENABLED)) {
            throw new AppException(ResultCode.PARAM_ERROR, "任务不存在或已禁用");
        }
        if (orgId == null || tasks.stream().anyMatch(task -> !orgId.equals(task.getOrgId()))) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "无权引用该任务");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateBaseTask(BaseTaskUpdateParamsBO params) {
        BaseTask task = baseTaskMapper.selectOne(new LambdaQueryWrapper<BaseTask>()
                .eq(BaseTask::getId, params.getTaskId())
                .last("FOR UPDATE"));
        if (task == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "任务不存在");
        }
        if (!task.getOrgId().equals(params.getOrgId())) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "无权操作该任务");
        }

        String normalizedColor = normalizeColor(params.getColor());
        baseTaskMapper.update(null,
                new LambdaUpdateWrapper<BaseTask>()
                        .eq(BaseTask::getId, params.getTaskId())
                        .eq(BaseTask::getOrgId, params.getOrgId())
                        .set(BaseTask::getName, params.getName())
                        .set(BaseTask::getDescription, params.getDescription())
                        .set(BaseTask::getIcon, params.getIcon())
                        .set(BaseTask::getColor, normalizedColor)
                        .set(BaseTask::getMetaSchema, taskFormService.serializeFields(params.getSubmitFields()))
                        .set(BaseTask::getUpdatedAt, LocalDateTime.now(clock)));
    }

    @Transactional(rollbackFor = Exception.class)
    public void changeBaseTaskStatus(BaseTaskChangeStatusParamsBO params) {
        BaseTask task = baseTaskMapper.selectById(params.getTaskId());
        if (task == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "任务不存在");
        }
        if (!task.getOrgId().equals(params.getOrgId())) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "无权操作该任务");
        }
        baseTaskMapper.update(null,
                new LambdaUpdateWrapper<BaseTask>()
                        .eq(BaseTask::getId, params.getTaskId())
                        .ne(BaseTask::getStatus, params.getStatus())
                        .set(BaseTask::getStatus, params.getStatus())
                        .set(BaseTask::getUpdatedAt, LocalDateTime.now(clock))
        );
    }

    private String normalizeColor(String color) {
        if (color == null || color.isBlank()) {
            return null;
        }
        String normalized = color.trim().toLowerCase(Locale.ROOT);
        if (!COLORS.contains(normalized)) {
            throw new AppException(ResultCode.PARAM_ERROR,
                    "主题色必须是 blue、green、amber、rose、violet、cyan、orange 或 indigo");
        }
        return normalized;
    }
}
