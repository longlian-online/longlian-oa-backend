package online.longlian.app.service.project;

import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.mapper.ProjectTaskAssigneeMapper;
import online.longlian.app.pojo.bo.common.UserSummaryBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetQueryParamsBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetResultBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetUpdateParamsBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetUpdateParamsBO.TaskAssigneeParamsBO;
import online.longlian.app.pojo.bo.workflow.basetask.BaseTaskDeletedEvent;
import online.longlian.app.pojo.bo.workflow.basetask.BaseTaskOptionResultBO;
import online.longlian.app.pojo.bo.workflow.template.TaskTemplatePresetSummaryResultBO;
import online.longlian.app.pojo.entity.Project;
import online.longlian.app.pojo.entity.ProjectTaskAssignee;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.app.service.user.UserSummaryResolver;
import online.longlian.app.service.workflow.basetask.BaseTaskService;
import online.longlian.app.service.workflow.template.TaskTemplateService;
import online.longlian.common.enumeration.Status;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProjectWorkflowPresetServiceTest {

    @Mock
    private PlanningAccessPolicy planningAccessPolicy;
    @Mock
    private ProjectMapper projectMapper;
    @Mock
    private ProjectTaskAssigneeMapper projectTaskAssigneeMapper;
    @Mock
    private TaskTemplateService taskTemplateService;
    @Mock
    private BaseTaskService baseTaskService;
    @Mock
    private OrganizationMembershipService organizationMembershipService;
    @Mock
    private UserSummaryResolver userSummaryResolver;

    private ProjectWorkflowPresetService service;
    private Clock clock;

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(Instant.parse("2026-12-07T00:00:00Z"), ZoneOffset.UTC);
        service = new ProjectWorkflowPresetService(
                planningAccessPolicy,
                projectMapper,
                projectTaskAssigneeMapper,
                taskTemplateService,
                baseTaskService,
                organizationMembershipService,
                userSummaryResolver,
                clock);
    }

    @Test
    void shouldRejectGetPresetWhenOpenCallerIsNotLeader() {
        Project project = Project.builder().id(10L).orgId(1L).leaderId(100L).build();
        when(planningAccessPolicy.requireVisibleProject(10L, 1L)).thenReturn(project);

        assertThatThrownBy(() -> service.getPreset(ProjectWorkflowPresetQueryParamsBO.builder()
                .projectId(10L).orgId(1L).viewerUserId(200L).allowAdminOverride(false).build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());

        verifyNoInteractions(taskTemplateService, projectTaskAssigneeMapper);
    }

    @Test
    void shouldReturnFilteredAndSortedPresetForManager() {
        Project project = Project.builder().id(10L).orgId(1L).leaderId(100L).defaultTaskTemplateId(50L).build();
        when(planningAccessPolicy.requireVisibleProject(10L, 1L)).thenReturn(project);
        when(taskTemplateService.findEnabledPresetTemplate(50L, 1L, 100L))
                .thenReturn(new TaskTemplatePresetSummaryResultBO(50L, "常规流程", true));
        when(projectTaskAssigneeMapper.listByProjectId(10L)).thenReturn(List.of(
                ProjectTaskAssignee.builder().baseTaskId(20L).userId(301L).build(),
                ProjectTaskAssignee.builder().baseTaskId(21L).userId(302L).build(),
                ProjectTaskAssignee.builder().baseTaskId(22L).userId(303L).build()));
        when(baseTaskService.findEnabledByIds(1L, List.of(20L, 21L, 22L))).thenReturn(Map.of(
                20L, new BaseTaskOptionResultBO(20L, "嵌字", "type", null, "", Status.ENABLED),
                21L, new BaseTaskOptionResultBO(21L, "翻译", "languages", null, "", Status.ENABLED)));
        when(organizationMembershipService.filterEnabledMemberUserIds(1L, List.of(301L, 302L, 303L)))
                .thenReturn(Set.of(301L, 302L));
        when(userSummaryResolver.resolveByIds(Set.of(301L, 302L))).thenReturn(Map.of(
                301L, new UserSummaryBO(301L, "user_b", "  ", null, null, "https://avatar/b"),
                302L, new UserSummaryBO(302L, "user_a", " 小a ", null, null, null)));

        ProjectWorkflowPresetResultBO result = service.getPreset(ProjectWorkflowPresetQueryParamsBO.builder()
                .projectId(10L).orgId(1L).viewerUserId(100L).allowAdminOverride(true).build());

        verify(planningAccessPolicy).requireManager(100L, 100L, 1L, "仅企划负责人可查看默认分工");
        assertThat(result.getDefaultTaskTemplateId()).isEqualTo(50L);
        assertThat(result.getDefaultTaskTemplateName()).isEqualTo("常规流程");
        assertThat(result.isTemplateUsable()).isTrue();
        assertThat(result.getAssignees()).hasSize(2);
        assertThat(result.getAssignees().get(0).getBaseTaskName()).isEqualTo("嵌字");
        assertThat(result.getAssignees().get(0).getNickname()).isEqualTo("user_b");
        assertThat(result.getAssignees().get(0).getAvatarUrl()).isEqualTo("https://avatar/b");
        assertThat(result.getAssignees().get(1).getBaseTaskName()).isEqualTo("翻译");
        assertThat(result.getAssignees().get(1).getNickname()).isEqualTo("小a");
    }

    @Test
    void shouldReturnEmptyAssigneesWhenRowsOrEnabledEntitiesAreEmpty() {
        Project project = Project.builder().id(10L).orgId(1L).leaderId(100L).build();
        when(planningAccessPolicy.requireVisibleProject(10L, 1L)).thenReturn(project);
        when(projectTaskAssigneeMapper.listByProjectId(10L)).thenReturn(List.of());

        ProjectWorkflowPresetResultBO emptyRows = service.getPreset(ProjectWorkflowPresetQueryParamsBO.builder()
                .projectId(10L).orgId(1L).viewerUserId(100L).allowAdminOverride(false).build());
        assertThat(emptyRows.getDefaultTaskTemplateId()).isNull();
        assertThat(emptyRows.isTemplateUsable()).isFalse();
        assertThat(emptyRows.getAssignees()).isEmpty();

        when(projectTaskAssigneeMapper.listByProjectId(10L)).thenReturn(List.of(
                ProjectTaskAssignee.builder().baseTaskId(20L).userId(301L).build()));
        when(baseTaskService.findEnabledByIds(1L, List.of(20L))).thenReturn(Map.of());
        assertThat(service.getPreset(ProjectWorkflowPresetQueryParamsBO.builder()
                .projectId(10L).orgId(1L).viewerUserId(100L).allowAdminOverride(false).build())
                .getAssignees()).isEmpty();

        when(baseTaskService.findEnabledByIds(1L, List.of(20L))).thenReturn(Map.of(
                20L, new BaseTaskOptionResultBO(20L, "翻译", "languages", null, "", Status.ENABLED)));
        when(organizationMembershipService.filterEnabledMemberUserIds(1L, List.of(301L))).thenReturn(Set.of());
        assertThat(service.getPreset(ProjectWorkflowPresetQueryParamsBO.builder()
                .projectId(10L).orgId(1L).viewerUserId(100L).allowAdminOverride(false).build())
                .getAssignees()).isEmpty();
    }

    @Test
    void shouldRejectInvalidOrDuplicateBaseTaskInUpdate() {
        Project project = Project.builder().id(10L).orgId(1L).leaderId(100L).build();
        when(planningAccessPolicy.lockEnabledProject(10L, 1L)).thenReturn(project);

        assertThatThrownBy(() -> service.updatePreset(ProjectWorkflowPresetUpdateParamsBO.builder()
                .projectId(10L).orgId(1L).operatorId(100L).allowAdminOverride(false)
                .assignees(List.of(new TaskAssigneeParamsBO(0L, 301L))).build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        assertThatThrownBy(() -> service.updatePreset(ProjectWorkflowPresetUpdateParamsBO.builder()
                .projectId(10L).orgId(1L).operatorId(100L).allowAdminOverride(false)
                .assignees(List.of(
                        new TaskAssigneeParamsBO(20L, 301L),
                        new TaskAssigneeParamsBO(20L, 302L))).build()))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        verify(projectMapper, never()).updateDefaultTaskTemplateId(any(), any(), any());
    }

    @Test
    void shouldUpdateTemplateAndReplaceAssigneesAtomically() {
        Project project = Project.builder().id(10L).orgId(1L).leaderId(100L).defaultTaskTemplateId(40L).build();
        when(planningAccessPolicy.lockEnabledProject(10L, 1L)).thenReturn(project);

        service.updatePreset(ProjectWorkflowPresetUpdateParamsBO.builder()
                .projectId(10L).orgId(1L).operatorId(100L).allowAdminOverride(true)
                .defaultTaskTemplateId(50L)
                .assignees(List.of(
                        new TaskAssigneeParamsBO(20L, 301L),
                        new TaskAssigneeParamsBO(21L, 301L)))
                .build());

        LocalDateTime now = LocalDateTime.now(clock);
        verify(planningAccessPolicy).requireManager(100L, 100L, 1L, "仅企划负责人可编辑默认分工");
        verify(baseTaskService).lockBaseTasks(1L, List.of(20L, 21L));
        verify(organizationMembershipService).requireAssignableMember(301L, 1L);
        verify(taskTemplateService).requireAssignablePresetTemplate(50L, 1L, 100L, 40L);
        verify(projectMapper).updateDefaultTaskTemplateId(10L, 50L, now);
        verify(projectTaskAssigneeMapper).deleteByProjectId(10L);

        ArgumentCaptor<ProjectTaskAssignee> captor = ArgumentCaptor.forClass(ProjectTaskAssignee.class);
        verify(projectTaskAssigneeMapper, org.mockito.Mockito.times(2)).insert(captor.capture());
        assertThat(captor.getAllValues()).extracting(ProjectTaskAssignee::getBaseTaskId).containsExactly(20L, 21L);
    }

    @Test
    void shouldClearPresetWhenAssigneesNullAndCleanupOnBaseTaskDeleted() {
        Project project = Project.builder().id(10L).orgId(1L).leaderId(100L).build();
        when(planningAccessPolicy.lockEnabledProject(10L, 1L)).thenReturn(project);

        service.updatePreset(ProjectWorkflowPresetUpdateParamsBO.builder()
                .projectId(10L).orgId(1L).operatorId(100L).allowAdminOverride(false)
                .defaultTaskTemplateId(null).assignees(null).build());

        verify(baseTaskService, never()).lockBaseTasks(eq(1L), any());
        verify(projectMapper).updateDefaultTaskTemplateId(10L, null, LocalDateTime.now(clock));
        verify(projectTaskAssigneeMapper).deleteByProjectId(10L);

        ProjectPresetCleanupListener listener = new ProjectPresetCleanupListener(projectTaskAssigneeMapper);
        listener.onBaseTaskDeleted(null);
        listener.onBaseTaskDeleted(new BaseTaskDeletedEvent(null));
        listener.onBaseTaskDeleted(new BaseTaskDeletedEvent(99L));
        verify(projectTaskAssigneeMapper).deleteByBaseTaskId(99L);

        when(projectTaskAssigneeMapper.deleteByBaseTaskId(100L)).thenThrow(new RuntimeException("db error"));
        assertThatCode(() -> listener.onBaseTaskDeleted(new BaseTaskDeletedEvent(100L)))
                .doesNotThrowAnyException();
        verify(projectTaskAssigneeMapper).deleteByBaseTaskId(100L);
    }

    @Test
    void shouldRejectPersonalTemplatesWhenAllowPersonalTemplateIsFalse() {
        Project project = Project.builder().id(10L).orgId(1L).leaderId(100L).defaultTaskTemplateId(50L).build();
        when(planningAccessPolicy.requireVisibleProject(10L, 1L)).thenReturn(project);
        when(planningAccessPolicy.lockEnabledProject(10L, 1L)).thenReturn(project);
        when(taskTemplateService.findEnabledPresetTemplate(50L, 1L, 100L, false)).thenReturn(null);
        when(projectTaskAssigneeMapper.listByProjectId(10L)).thenReturn(List.of());

        ProjectWorkflowPresetResultBO preset = service.getPreset(ProjectWorkflowPresetQueryParamsBO.builder()
                .projectId(10L).orgId(1L).viewerUserId(100L)
                .allowAdminOverride(false).allowPersonalTemplate(false).build());
        assertThat(preset.getDefaultTaskTemplateId()).isNull();
        assertThat(preset.isTemplateUsable()).isFalse();

        service.updatePreset(ProjectWorkflowPresetUpdateParamsBO.builder()
                .projectId(10L).orgId(1L).operatorId(100L)
                .allowAdminOverride(false).allowPersonalTemplate(false)
                .defaultTaskTemplateId(60L).assignees(List.of()).build());
        verify(taskTemplateService).requireAssignablePresetTemplate(60L, 1L, 100L, 50L, false);
    }
}
