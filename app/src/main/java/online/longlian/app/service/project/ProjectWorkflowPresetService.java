package online.longlian.app.service.project;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.mapper.ProjectTaskAssigneeMapper;
import online.longlian.app.pojo.bo.common.UserSummaryBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetQueryParamsBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetResultBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetResultBO.TaskAssigneeResultBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetUpdateParamsBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetUpdateParamsBO.TaskAssigneeParamsBO;
import online.longlian.app.pojo.bo.workflow.basetask.BaseTaskOptionResultBO;
import online.longlian.app.pojo.bo.workflow.template.TaskTemplatePresetSummaryResultBO;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.ProjectTaskAssignee;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.app.service.user.UserSummaryResolver;
import online.longlian.app.service.workflow.basetask.BaseTaskService;
import online.longlian.app.service.workflow.template.TaskTemplateService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class ProjectWorkflowPresetService {

    private final PlanningAccessPolicy planningAccessPolicy;
    private final ProjectMapper projectMapper;
    private final ProjectTaskAssigneeMapper projectTaskAssigneeMapper;
    private final TaskTemplateService taskTemplateService;
    private final BaseTaskService baseTaskService;
    private final OrganizationMembershipService organizationMembershipService;
    private final UserSummaryResolver userSummaryResolver;
    private final Clock clock;

    public ProjectWorkflowPresetResultBO getPreset(ProjectWorkflowPresetQueryParamsBO params) {
        Project project = planningAccessPolicy.requireVisibleProject(params.getProjectId(), params.getOrgId());
        requirePresetAccess(project, params.getViewerUserId(), params.isAllowAdminOverride(), "仅企划负责人可查看默认分工");

        TaskTemplatePresetSummaryResultBO template = params.isAllowPersonalTemplate()
                ? taskTemplateService.findEnabledPresetTemplate(
                        project.getDefaultTaskTemplateId(), params.getOrgId(), params.getViewerUserId())
                : taskTemplateService.findEnabledPresetTemplate(
                        project.getDefaultTaskTemplateId(), params.getOrgId(), params.getViewerUserId(), false);

        List<ProjectTaskAssignee> rows = projectTaskAssigneeMapper.listByProjectId(project.getId());
        List<TaskAssigneeResultBO> assignees = resolveActiveAssignees(params.getOrgId(), rows);

        return ProjectWorkflowPresetResultBO.builder()
                .defaultTaskTemplateId(template == null ? null : template.id())
                .defaultTaskTemplateName(template == null ? null : template.name())
                .templateUsable(template != null && template.usableByViewer())
                .assignees(assignees)
                .build();
    }

    @Transactional(rollbackFor = Exception.class)
    public void updatePreset(ProjectWorkflowPresetUpdateParamsBO params) {
        Project project = planningAccessPolicy.lockEnabledProject(params.getProjectId(), params.getOrgId());
        requirePresetAccess(project, params.getOperatorId(), params.isAllowAdminOverride(), "仅企划负责人可编辑默认分工");

        List<TaskAssigneeParamsBO> items = params.getAssignees() == null ? List.of() : params.getAssignees();
        LinkedHashSet<Long> baseTaskIds = new LinkedHashSet<>();
        LinkedHashSet<Long> assigneeUserIds = new LinkedHashSet<>();
        for (TaskAssigneeParamsBO item : items) {
            if (item.getBaseTaskId() == null || item.getBaseTaskId() <= 0) {
                throw new AppException(ResultCode.PARAM_ERROR, "原子任务不能为空");
            }
            if (!baseTaskIds.add(item.getBaseTaskId())) {
                throw new AppException(ResultCode.PARAM_ERROR, "同一原子任务不能重复配置固定组员");
            }
            assigneeUserIds.add(item.getUserId());
        }

        if (!baseTaskIds.isEmpty()) {
            baseTaskService.lockBaseTasks(params.getOrgId(), new ArrayList<>(baseTaskIds));
        }
        for (Long userId : assigneeUserIds) {
            organizationMembershipService.requireAssignableMember(userId, params.getOrgId());
        }

        if (params.isAllowPersonalTemplate()) {
            taskTemplateService.requireAssignablePresetTemplate(
                    params.getDefaultTaskTemplateId(),
                    params.getOrgId(),
                    params.getOperatorId(),
                    project.getDefaultTaskTemplateId());
        } else {
            taskTemplateService.requireAssignablePresetTemplate(
                    params.getDefaultTaskTemplateId(),
                    params.getOrgId(),
                    params.getOperatorId(),
                    project.getDefaultTaskTemplateId(),
                    false);
        }

        LocalDateTime now = LocalDateTime.now(clock);
        projectMapper.updateDefaultTaskTemplateId(project.getId(), params.getDefaultTaskTemplateId(), now);
        projectTaskAssigneeMapper.deleteByProjectId(project.getId());
        for (TaskAssigneeParamsBO item : items) {
            projectTaskAssigneeMapper.insert(ProjectTaskAssignee.builder()
                    .orgId(params.getOrgId())
                    .projectId(project.getId())
                    .baseTaskId(item.getBaseTaskId())
                    .userId(item.getUserId())
                    .createdAt(now)
                    .updatedAt(now)
                    .build());
        }
    }

    private void requirePresetAccess(Project project, Long userId, boolean allowAdminOverride, String deniedMessage) {
        if (allowAdminOverride) {
            planningAccessPolicy.requireManager(project.getLeaderId(), userId, project.getOrgId(), deniedMessage);
            return;
        }
        if (!Objects.equals(project.getLeaderId(), userId)) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, deniedMessage);
        }
    }

    private List<TaskAssigneeResultBO> resolveActiveAssignees(Long orgId, List<ProjectTaskAssignee> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        List<Long> baseTaskIds = rows.stream().map(ProjectTaskAssignee::getBaseTaskId).distinct().toList();
        Map<Long, BaseTaskOptionResultBO> enabledTasks = baseTaskService.findEnabledByIds(orgId, baseTaskIds);
        if (enabledTasks.isEmpty()) {
            return List.of();
        }

        List<Long> userIds = rows.stream().map(ProjectTaskAssignee::getUserId).distinct().toList();
        Set<Long> enabledMemberIds = organizationMembershipService.filterEnabledMemberUserIds(orgId, userIds);
        if (enabledMemberIds.isEmpty()) {
            return List.of();
        }

        Map<Long, UserSummaryBO> userSummaries = userSummaryResolver.resolveByIds(enabledMemberIds);
        return rows.stream()
                .filter(row -> enabledTasks.containsKey(row.getBaseTaskId())
                        && enabledMemberIds.contains(row.getUserId())
                        && userSummaries.containsKey(row.getUserId()))
                .map(row -> {
                    BaseTaskOptionResultBO task = enabledTasks.get(row.getBaseTaskId());
                    UserSummaryBO user = userSummaries.get(row.getUserId());
                    String displayName = StringUtils.hasText(user.nickname())
                            ? user.nickname().trim()
                            : user.username();
                    return TaskAssigneeResultBO.builder()
                            .baseTaskId(task.id())
                            .baseTaskName(task.name())
                            .baseTaskIcon(task.icon())
                            .userId(user.id())
                            .nickname(displayName)
                            .avatarUrl(user.avatarUrl())
                            .build();
                })
                .toList();
    }
}
