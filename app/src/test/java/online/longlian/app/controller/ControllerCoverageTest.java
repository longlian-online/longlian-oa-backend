package online.longlian.app.controller;

import jakarta.servlet.http.HttpServletRequest;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.resolver.SessionContext;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.security.CurrentUserContext;
import online.longlian.app.controller.admin.AdminSessionController;
import online.longlian.app.controller.app.ItemTaskFlowController;
import online.longlian.app.controller.app.TaskInstanceController;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceDetailResultBO;
import online.longlian.app.pojo.dto.app.ItemTaskFlowUpdateDTO;
import online.longlian.app.pojo.dto.app.TaskSubmitDTO;
import online.longlian.app.service.auth.admin.AdminSessionService;
import online.longlian.app.service.workflow.basetask.BaseTaskService;
import online.longlian.app.service.workflow.flow.ItemTaskFlowService;
import online.longlian.app.service.workflow.task.TaskInstanceService;
import online.longlian.app.usecase.mytask.MyTaskService;
import online.longlian.app.usecase.taskplaza.TaskPlazaService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ControllerCoverageTest {

    @Mock
    private AdminSessionService adminSessionService;
    @Mock
    private CurrentUserContext currentUserContext;
    @Mock
    private ItemTaskFlowService itemTaskFlowService;
    @Mock
    private TaskInstanceService taskInstanceService;
    @Mock
    private TaskPlazaService taskPlazaService;
    @Mock
    private BaseTaskService baseTaskService;
    @Mock
    private MyTaskService myTaskService;

    @Test
    void adminSessionControllerLogoutEarlyReturns() {
        AdminSessionController controller = new AdminSessionController(adminSessionService, currentUserContext);
        HttpServletRequest req = mock(HttpServletRequest.class);

        when(req.getHeader("Authorization")).thenReturn(null);
        controller.logout(req);
        verifyNoInteractions(adminSessionService);

        when(req.getHeader("Authorization")).thenReturn("Bearer tok");
        when(currentUserContext.getAdminId()).thenReturn(null);
        controller.logout(req);
        verifyNoInteractions(adminSessionService);
    }

    @Test
    void itemTaskFlowControllerParseRevisionErrors() {
        ItemTaskFlowController controller = new ItemTaskFlowController(itemTaskFlowService);
        SessionContext ctx = new SessionContext(1L, 10L);

        var nodeWithBadRev = new online.longlian.app.pojo.dto.app.ItemTaskFlowNodeUpdateDTO();
        nodeWithBadRev.setId(1L);
        nodeWithBadRev.setBaseTaskId(2L);
        nodeWithBadRev.setSort(1);
        nodeWithBadRev.setParallelSort(1);
        nodeWithBadRev.setRevision("not-a-number");
        ItemTaskFlowUpdateDTO dto1 = new ItemTaskFlowUpdateDTO();
        dto1.setNodes(List.of(nodeWithBadRev));
        assertThatThrownBy(() -> controller.updateItemTaskFlow(ctx, 1L, dto1))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        var missingRevNode = new online.longlian.app.pojo.dto.app.ItemTaskFlowNodeUpdateDTO();
        missingRevNode.setId(1L);
        missingRevNode.setBaseTaskId(2L);
        missingRevNode.setSort(1);
        missingRevNode.setParallelSort(1);
        missingRevNode.setRevision("  ");
        ItemTaskFlowUpdateDTO dto2 = new ItemTaskFlowUpdateDTO();
        dto2.setNodes(List.of(missingRevNode));
        assertThatThrownBy(() -> controller.updateItemTaskFlow(ctx, 1L, dto2))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());
    }

    @Test
    void taskInstanceControllerDraftEndpointsAndNullDisplayFields() {
        TaskInstanceController controller = new TaskInstanceController(
                taskInstanceService, taskPlazaService, baseTaskService, myTaskService);
        SessionContext ctx = new SessionContext(1L, 10L);

        when(taskInstanceService.getTaskDraft(any())).thenReturn(Map.of("k", "v"));
        assertThat(controller.getTaskDraft(ctx, 5L).getValues()).containsEntry("k", "v");

        when(taskInstanceService.saveTaskDraft(any())).thenReturn(99L);
        TaskSubmitDTO submitDTO = new TaskSubmitDTO();
        submitDTO.setValues(Map.of("k", "v"));
        assertThat(controller.saveTaskDraft(ctx, 5L, submitDTO)).isEqualTo(99L);

        controller.submitTaskDraft(ctx, 5L);
        verify(taskInstanceService).submitTaskDraft(any());

        TaskInstanceDetailResultBO detailBO = new TaskInstanceDetailResultBO();
        detailBO.setSubmission(new TaskInstanceDetailResultBO.TaskSubmissionResultBO(null, null, null));
        when(taskInstanceService.getTaskInstanceDetail(any())).thenReturn(detailBO);
        assertThat(controller.getTaskInstanceDetail(ctx, 5L).getSubmission().fields()).isEmpty();
    }
}
