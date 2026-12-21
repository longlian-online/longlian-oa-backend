package online.longlian.app.controller.open;

import online.longlian.app.common.constants.OpenApiConstants;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.infra.idempotency.OpenWriteCommandService;
import online.longlian.app.pojo.bo.workflow.task.TaskClaimResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskDraftValuesResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskHandoverNoteResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceAssignParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceProxySubmitParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceRejectParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskSubmissionVersionResultBO;
import online.longlian.app.pojo.dto.open.OpenTaskAssignDTO;
import online.longlian.app.pojo.dto.open.OpenTaskProxySubmitDTO;
import online.longlian.app.pojo.dto.open.OpenTaskRejectDTO;
import online.longlian.app.pojo.dto.open.OpenTaskResetDTO;
import online.longlian.app.pojo.dto.open.OpenTaskSubmitDTO;
import online.longlian.app.pojo.vo.open.OpenTaskClaimVO;
import online.longlian.app.pojo.vo.open.OpenTaskDraftVO;
import online.longlian.app.pojo.vo.open.OpenTaskHandoverNoteVO;
import online.longlian.app.pojo.vo.open.OpenTaskSubmitVO;
import online.longlian.app.service.workflow.task.TaskInstanceReadSupport;
import online.longlian.app.service.workflow.task.TaskInstanceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OpenTaskCollaborationControllerTest {

    @Mock
    private OpenWriteCommandService writeService;
    @Mock
    private TaskInstanceService taskInstanceService;
    @Mock
    private TaskInstanceReadSupport taskInstanceReadSupport;

    private OpenTaskCollaborationController controller;
    private final OpenApiPrincipal principal = new OpenApiPrincipal(1L, 10L, 20L);

    @BeforeEach
    void setUp() {
        lenient().when(writeService.execute(any(), any())).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(1)).get());
        OpenTaskCommandService commandService = new OpenTaskCommandService(taskInstanceService, taskInstanceReadSupport);
        OpenTaskQueryService queryService = new OpenTaskQueryService(taskInstanceService, taskInstanceReadSupport);
        controller = new OpenTaskCollaborationController(writeService, commandService, queryService);
    }

    private MockHttpServletRequest req() {
        MockHttpServletRequest r = new MockHttpServletRequest("POST", "/open/v1/tasks/500");
        r.addHeader("X-Idempotency-Key", "idem-task");
        r.setAttribute(OpenApiConstants.BODY_HASH_ATTRIBUTE, "hash");
        return r;
    }

    @Test
    void handoverNotesRejectResetAssignProxySubmitAndDrafts_delegateWithPlanningOverride() {
        LocalDateTime now = LocalDateTime.of(2026, 5, 1, 12, 0);
        when(taskInstanceService.listPreviousStageHandoverNotes(any())).thenReturn(List.of(
                new TaskHandoverNoteResultBO("499", "翻译",
                        new TaskSubmissionVersionResultBO.TaskParticipantResultBO("88", "译者", "avatar"),
                        now, "注意术语")));
        List<OpenTaskHandoverNoteVO> notes = controller.listHandoverNotes(principal, 500L);
        assertThat(notes).singleElement().satisfies(n -> {
            assertThat(n.getTaskInstanceId()).isEqualTo(499L);
            assertThat(n.getSubmitter().getUserId()).isEqualTo(88L);
            assertThat(n.getHandoverNote()).isEqualTo("注意术语");
        });

        OpenTaskRejectDTO rejectDto = new OpenTaskRejectDTO();
        rejectDto.setExpectedRevision(2L);
        rejectDto.setReviewComment(" 漏译第2页 ");
        assertThat(controller.rejectTask(req(), principal, 500L, rejectDto)).isNull();
        ArgumentCaptor<TaskInstanceRejectParamsBO> rejectCaptor =
                ArgumentCaptor.forClass(TaskInstanceRejectParamsBO.class);
        verify(taskInstanceService).rejectTask(rejectCaptor.capture());
        assertThat(rejectCaptor.getValue().isAllowAdminOverride()).isTrue();
        assertThat(rejectCaptor.getValue().getReviewComment()).isEqualTo("漏译第2页");

        assertThat(controller.resetTask(req(), principal, 500L, null)).isNull();
        OpenTaskResetDTO resetDto = new OpenTaskResetDTO();
        resetDto.setExpectedRevision(3L);
        assertThat(controller.resetTask(req(), principal, 500L, resetDto)).isNull();

        when(taskInstanceService.assignTask(any())).thenReturn(new TaskClaimResultBO(true));
        OpenTaskAssignDTO assignDto = new OpenTaskAssignDTO();
        assignDto.setAssigneeId(99L);
        assignDto.setExpectedRevision(0L);
        OpenTaskClaimVO claimVo = (OpenTaskClaimVO) controller.assignTask(req(), principal, 500L, assignDto);
        assertThat(claimVo.isAutoJoinedProject()).isTrue();
        ArgumentCaptor<TaskInstanceAssignParamsBO> assignCaptor =
                ArgumentCaptor.forClass(TaskInstanceAssignParamsBO.class);
        verify(taskInstanceService).assignTask(assignCaptor.capture());
        assertThat(assignCaptor.getValue().isAllowAdminOverride()).isTrue();

        when(taskInstanceReadSupport.requireLatestSubmissionVersionNoForUpdate(500L)).thenReturn(1, 2);
        OpenTaskProxySubmitDTO proxyDto = new OpenTaskProxySubmitDTO();
        proxyDto.setAssigneeId(99L);
        proxyDto.setSubmittedAt(now);
        proxyDto.setExpectedRevision(0L);
        proxyDto.setValues(Map.of("k", "v"));
        proxyDto.setHandoverNote("代交备注");
        OpenTaskSubmitVO proxyVo = (OpenTaskSubmitVO) controller.proxySubmitTask(req(), principal, 500L, proxyDto);
        assertThat(proxyVo.getVersionNo()).isEqualTo(1);
        ArgumentCaptor<TaskInstanceProxySubmitParamsBO> proxyCaptor =
                ArgumentCaptor.forClass(TaskInstanceProxySubmitParamsBO.class);
        verify(taskInstanceService).proxySubmitTask(proxyCaptor.capture());
        assertThat(proxyCaptor.getValue().isAllowAdminOverride()).isTrue();

        when(taskInstanceService.getTaskDraft(any())).thenReturn(
                new TaskDraftValuesResultBO(Map.of("k", "draft"), "草稿备注"));
        OpenTaskDraftVO draftVo = controller.getTaskDraft(principal, 500L);
        assertThat(draftVo.getValues()).containsEntry("k", "draft");
        assertThat(draftVo.getHandoverNote()).isEqualTo("草稿备注");

        OpenTaskSubmitDTO saveDraftDto = new OpenTaskSubmitDTO();
        saveDraftDto.setValues(Map.of("k", "draft2"));
        saveDraftDto.setHandoverNote("草稿备注2");
        assertThat(controller.saveTaskDraft(req(), principal, 500L, saveDraftDto)).isNull();
        verify(taskInstanceService).saveTaskDraft(any());

        OpenTaskSubmitVO draftSubmitted = (OpenTaskSubmitVO) controller.submitTaskDraft(req(), principal, 500L);
        assertThat(draftSubmitted.getVersionNo()).isEqualTo(2);
    }
}
