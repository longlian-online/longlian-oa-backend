package online.longlian.app.controller.open;

import online.longlian.app.common.constants.OpenApiConstants;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.infra.idempotency.OpenWriteCommandService;
import online.longlian.app.pojo.bo.project.ProjectAttachmentCreateParamsBO;
import online.longlian.app.pojo.bo.project.ProjectAttachmentDeleteParamsBO;
import online.longlian.app.pojo.bo.project.ProjectDeleteParamsBO;
import online.longlian.app.pojo.bo.project.ProjectPatchParamsBO;
import online.longlian.app.pojo.bo.project.ProjectTransferLeaderParamsBO;
import online.longlian.app.pojo.bo.project.ProjectUpdateParamsBO;
import online.longlian.app.pojo.dto.open.OpenDeletionReasonDTO;
import online.longlian.app.pojo.dto.open.OpenProjectAttachmentCreateDTO;
import online.longlian.app.pojo.dto.open.OpenProjectCustomFieldDTO;
import online.longlian.app.pojo.dto.open.OpenProjectPatchDTO;
import online.longlian.app.pojo.dto.open.OpenProjectTagDTO;
import online.longlian.app.pojo.dto.open.OpenProjectTransferLeaderDTO;
import online.longlian.app.pojo.dto.open.OpenProjectUpdateDTO;
import online.longlian.app.pojo.vo.open.OpenResourceCreatedVO;
import online.longlian.app.service.project.ProjectAttachmentService;
import online.longlian.app.service.project.ProjectService;
import online.longlian.app.usecase.deletion.DeletionRequestService;
import online.longlian.common.enumeration.ProjectStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.List;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OpenProjectLifecycleControllerTest {

    @Mock
    private OpenWriteCommandService writeService;
    @Mock
    private ProjectService projectService;
    @Mock
    private online.longlian.app.service.project.ProjectMaintainerService projectMaintainerService;
    @Mock
    private ProjectAttachmentService projectAttachmentService;
    @Mock
    private DeletionRequestService deletionRequestService;

    private OpenProjectLifecycleController controller;
    private final OpenApiPrincipal principal = new OpenApiPrincipal(1L, 10L, 20L);

    @BeforeEach
    void setUp() {
        when(writeService.execute(any(), any())).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(1)).get());
        controller = new OpenProjectLifecycleController(
                writeService, projectService, projectMaintainerService, projectAttachmentService, deletionRequestService);
    }

    private MockHttpServletRequest req() {
        MockHttpServletRequest r = new MockHttpServletRequest("POST", "/open/v1/projects/100");
        r.addHeader("X-Idempotency-Key", "idem-p");
        r.setAttribute(OpenApiConstants.BODY_HASH_ATTRIBUTE, "hash");
        return r;
    }

    @Test
    void updateAndPatchProject_allowsPlanningOverrideAndValidatesEmptyOrBlankPatch() {
        OpenProjectUpdateDTO updateDto = new OpenProjectUpdateDTO();
        updateDto.setTitle(" 新企划 ");
        updateDto.setAlias(" P1 ");
        updateDto.setDescription("简介");
        updateDto.setTags(List.of(new OpenProjectTagDTO("连载", "周刊", "blue")));
        updateDto.setCustomFields(List.of(new OpenProjectCustomFieldDTO("原作", "甲")));
        updateDto.setStatus(ProjectStatus.COMPLETED);
        assertThat(controller.updateProject(req(), principal, 100L, updateDto)).isNull();

        ArgumentCaptor<ProjectUpdateParamsBO> updateCaptor = ArgumentCaptor.forClass(ProjectUpdateParamsBO.class);
        verify(projectService).updateProject(updateCaptor.capture());
        assertThat(updateCaptor.getValue().isAllowAdminOverride()).isTrue();
        assertThat(updateCaptor.getValue().getTitle()).isEqualTo("新企划");
        assertThat(updateCaptor.getValue().getMetadata()).contains("\"tags\"").contains("\"fields\"");

        OpenProjectUpdateDTO nullMetaDto = new OpenProjectUpdateDTO();
        nullMetaDto.setTitle("无元数据企划");
        nullMetaDto.setAlias("");
        nullMetaDto.setDescription("");
        nullMetaDto.setTags(null);
        nullMetaDto.setCustomFields(null);
        assertThat(controller.updateProject(req(), principal, 100L, nullMetaDto)).isNull();

        assertThatThrownBy(() -> controller.patchProject(req(), principal, 100L, new OpenProjectPatchDTO()))
                .isInstanceOf(AppException.class);

        OpenProjectPatchDTO blankTitlePatch = new OpenProjectPatchDTO();
        blankTitlePatch.setTitle("   ");
        assertThatThrownBy(() -> controller.patchProject(req(), principal, 100L, blankTitlePatch))
                .isInstanceOf(AppException.class);

        OpenProjectPatchDTO patchDto = new OpenProjectPatchDTO();
        patchDto.setTitle(" 局部改名 ");
        patchDto.setTags(List.of());
        patchDto.setCustomFields(List.of(new OpenProjectCustomFieldDTO("原作", "乙")));
        assertThat(controller.patchProject(req(), principal, 100L, patchDto)).isNull();

        ArgumentCaptor<ProjectPatchParamsBO> patchCaptor = ArgumentCaptor.forClass(ProjectPatchParamsBO.class);
        verify(projectService).patchProject(patchCaptor.capture());
        assertThat(patchCaptor.getValue().isAllowAdminOverride()).isTrue();
        assertThat(patchCaptor.getValue().getTitle()).isEqualTo("局部改名");
        assertThat(patchCaptor.getValue().getAlias()).isNull();
        assertThat(patchCaptor.getValue().getTags()).isEmpty();
        assertThat(patchCaptor.getValue().getCustomFields()).hasSize(1);
    }

    @Test
    void transferDeleteAttachmentsAndWorkshop_delegateWithPlanningOverride() {
        OpenProjectTransferLeaderDTO leaderDto = new OpenProjectTransferLeaderDTO();
        leaderDto.setLeaderId(88L);
        assertThat(controller.transferLeader(req(), principal, 100L, leaderDto)).isNull();
        ArgumentCaptor<ProjectTransferLeaderParamsBO> leaderCaptor =
                ArgumentCaptor.forClass(ProjectTransferLeaderParamsBO.class);
        verify(projectService).transferLeader(leaderCaptor.capture());
        assertThat(leaderCaptor.getValue().isAllowAdminOverride()).isTrue();

        assertThat(controller.deleteProject(req(), principal, 100L)).isNull();
        ArgumentCaptor<ProjectDeleteParamsBO> delCaptor = ArgumentCaptor.forClass(ProjectDeleteParamsBO.class);
        verify(projectService).deleteProject(delCaptor.capture());
        assertThat(delCaptor.getValue().isAllowAdminOverride()).isTrue();

        OpenDeletionReasonDTO reasonDto = new OpenDeletionReasonDTO();
        reasonDto.setReason("停刊");
        assertThat(controller.createProjectDeletionRequest(req(), principal, 100L, reasonDto)).isNull();
        verify(deletionRequestService).createProjectRequest(100L, 10L, 20L, "停刊", true);

        when(projectAttachmentService.createProjectAttachment(any())).thenReturn(555L);
        OpenProjectAttachmentCreateDTO attDto = new OpenProjectAttachmentCreateDTO();
        attDto.setFileId(900L);
        OpenResourceCreatedVO attCreated =
                (OpenResourceCreatedVO) controller.createProjectAttachment(req(), principal, 100L, attDto);
        assertThat(attCreated.getId()).isEqualTo(555L);
        ArgumentCaptor<ProjectAttachmentCreateParamsBO> attCreateCaptor =
                ArgumentCaptor.forClass(ProjectAttachmentCreateParamsBO.class);
        verify(projectAttachmentService).createProjectAttachment(attCreateCaptor.capture());
        assertThat(attCreateCaptor.getValue().isAllowAdminOverride()).isTrue();

        assertThat(controller.deleteProjectAttachment(req(), principal, 100L, 555L)).isNull();
        ArgumentCaptor<ProjectAttachmentDeleteParamsBO> attDelCaptor =
                ArgumentCaptor.forClass(ProjectAttachmentDeleteParamsBO.class);
        verify(projectAttachmentService).deleteProjectAttachment(attDelCaptor.capture());
        assertThat(attDelCaptor.getValue().isAllowAdminOverride()).isTrue();

        assertThat(controller.addToWorkshop(req(), principal, 100L)).isNull();
        assertThat(controller.removeFromWorkshop(req(), principal, 100L)).isNull();
        verify(projectService).addToWorkshop(any());
        verify(projectService).removeFromWorkshop(any());
    }
}
