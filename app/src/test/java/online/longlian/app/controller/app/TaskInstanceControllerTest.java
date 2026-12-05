package online.longlian.app.controller.app;

import online.longlian.app.common.resolver.SessionContext;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceDetailResultBO;
import online.longlian.app.pojo.dto.app.TaskSubmitDTO;
import online.longlian.app.service.workflow.basetask.BaseTaskService;
import online.longlian.app.service.workflow.task.TaskInstanceService;
import online.longlian.app.usecase.mytask.MySubmissionService;
import online.longlian.app.usecase.mytask.MyTaskService;
import online.longlian.app.usecase.taskplaza.TaskPlazaService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskInstanceControllerTest {

    @Mock
    private TaskInstanceService taskInstanceService;
    @Mock
    private TaskPlazaService taskPlazaService;
    @Mock
    private BaseTaskService baseTaskService;
    @Mock
    private MyTaskService myTaskService;
    @Mock
    private MySubmissionService mySubmissionService;

    @Test
    void shouldDelegateDraftEndpointsAndHandleNullSubmissionFields() {
        TaskInstanceController controller = new TaskInstanceController(
                taskInstanceService, taskPlazaService, baseTaskService, myTaskService, mySubmissionService);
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
