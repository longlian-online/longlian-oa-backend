package online.longlian.app.controller.app;

import online.longlian.app.common.resolver.SessionContext;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetQueryParamsBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetResultBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetResultBO.TaskAssigneeResultBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetUpdateParamsBO;
import online.longlian.app.pojo.bo.project.ProjectWorkflowPresetUpdateParamsBO.TaskAssigneeParamsBO;
import online.longlian.app.pojo.dto.app.ProjectWorkflowPresetUpdateDTO;
import online.longlian.app.pojo.dto.app.ProjectWorkflowPresetUpdateDTO.TaskAssigneeItemDTO;
import online.longlian.app.pojo.vo.app.ProjectWorkflowPresetVO;
import online.longlian.app.service.project.ProjectService;
import online.longlian.app.service.project.ProjectWorkflowPresetService;
import online.longlian.app.usecase.deletion.DeletionRequestService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProjectControllerTest {

    @Mock
    private ProjectService projectService;

    @Mock
    private online.longlian.app.service.project.ProjectMaintainerService projectMaintainerService;

    @Mock
    private ProjectWorkflowPresetService projectWorkflowPresetService;

    @Mock
    private DeletionRequestService deletionRequestService;

    @Test
    void getWorkflowPreset_mapsResultAndEnablesAdminOverride() {
        ProjectController controller = new ProjectController(
                projectService, projectMaintainerService, projectWorkflowPresetService, deletionRequestService);
        when(projectWorkflowPresetService.getPreset(any())).thenReturn(ProjectWorkflowPresetResultBO.builder()
                .defaultTaskTemplateId(50L)
                .defaultTaskTemplateName("漫画标准五步")
                .templateUsable(true)
                .assignees(List.of(TaskAssigneeResultBO.builder()
                        .baseTaskId(20L)
                        .baseTaskName("翻译")
                        .baseTaskIcon("Languages")
                        .userId(301L)
                        .nickname("小a")
                        .avatarUrl("https://cdn.example.com/a.png")
                        .build()))
                .build());

        ProjectWorkflowPresetVO vo = controller.getWorkflowPreset(new SessionContext(100L, 1L), 10L);

        ArgumentCaptor<ProjectWorkflowPresetQueryParamsBO> captor =
                ArgumentCaptor.forClass(ProjectWorkflowPresetQueryParamsBO.class);
        verify(projectWorkflowPresetService).getPreset(captor.capture());
        assertThat(captor.getValue().getProjectId()).isEqualTo(10L);
        assertThat(captor.getValue().getOrgId()).isEqualTo(1L);
        assertThat(captor.getValue().getViewerUserId()).isEqualTo(100L);
        assertThat(captor.getValue().isAllowAdminOverride()).isTrue();

        assertThat(vo.getDefaultTaskTemplateId()).isEqualTo(50L);
        assertThat(vo.getDefaultTaskTemplateName()).isEqualTo("漫画标准五步");
        assertThat(vo.getTemplateUsable()).isTrue();
        assertThat(vo.getAssignees()).singleElement().satisfies(assignee -> {
            assertThat(assignee.getBaseTaskId()).isEqualTo(20L);
            assertThat(assignee.getBaseTaskName()).isEqualTo("翻译");
            assertThat(assignee.getBaseTaskIcon()).isEqualTo("Languages");
            assertThat(assignee.getUserId()).isEqualTo(301L);
            assertThat(assignee.getNickname()).isEqualTo("小a");
            assertThat(assignee.getAvatarUrl()).isEqualTo("https://cdn.example.com/a.png");
        });
    }

    @Test
    void updateWorkflowPreset_mapsDtoToUpdateParamsWithAdminOverride() {
        ProjectController controller = new ProjectController(
                projectService, projectMaintainerService, projectWorkflowPresetService, deletionRequestService);
        TaskAssigneeItemDTO assigneeDTO = new TaskAssigneeItemDTO();
        assigneeDTO.setBaseTaskId(20L);
        assigneeDTO.setUserId(301L);
        ProjectWorkflowPresetUpdateDTO dto = new ProjectWorkflowPresetUpdateDTO();
        dto.setDefaultTaskTemplateId(50L);
        dto.setAssignees(List.of(assigneeDTO));

        controller.updateWorkflowPreset(new SessionContext(100L, 1L), 10L, dto);

        ArgumentCaptor<ProjectWorkflowPresetUpdateParamsBO> captor =
                ArgumentCaptor.forClass(ProjectWorkflowPresetUpdateParamsBO.class);
        verify(projectWorkflowPresetService).updatePreset(captor.capture());
        ProjectWorkflowPresetUpdateParamsBO params = captor.getValue();
        assertThat(params.getProjectId()).isEqualTo(10L);
        assertThat(params.getOrgId()).isEqualTo(1L);
        assertThat(params.getOperatorId()).isEqualTo(100L);
        assertThat(params.isAllowAdminOverride()).isTrue();
        assertThat(params.getDefaultTaskTemplateId()).isEqualTo(50L);
        assertThat(params.getAssignees()).containsExactly(new TaskAssigneeParamsBO(20L, 301L));
    }
}
