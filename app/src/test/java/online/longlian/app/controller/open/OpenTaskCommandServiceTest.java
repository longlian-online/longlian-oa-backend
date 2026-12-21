package online.longlian.app.controller.open;

import online.longlian.app.common.constants.OpenApiConstants;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.infra.idempotency.OpenWriteCommandService;
import online.longlian.app.pojo.bo.workflow.task.TaskClaimResultBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceAbandonParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceOperateParamsBO;
import online.longlian.app.pojo.bo.workflow.task.TaskInstanceSubmitParamsBO;
import online.longlian.app.pojo.dto.open.OpenTaskAbandonDTO;
import online.longlian.app.pojo.dto.open.OpenTaskSubmitDTO;
import online.longlian.app.pojo.vo.open.OpenTaskClaimVO;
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

import java.util.Map;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OpenTaskCommandServiceTest {

    @Mock
    private TaskInstanceService taskInstanceService;

    @Mock
    private TaskInstanceReadSupport taskInstanceReadSupport;

    @Mock
    private OpenWriteCommandService openWriteCommandService;

    private OpenTaskCommandService openTaskCommandService;

    @BeforeEach
    void setUp() {
        openTaskCommandService = new OpenTaskCommandService(taskInstanceService, taskInstanceReadSupport);
    }

    @Test
    void shouldClaimTaskAndReturnAutoJoinedFlag() {
        when(taskInstanceService.claimTask(any(TaskInstanceOperateParamsBO.class)))
                .thenReturn(new TaskClaimResultBO(true));

        OpenTaskClaimVO vo = openTaskCommandService.claimTask(100L, 11L, 22L);

        verify(taskInstanceReadSupport).requireOrgVisibleInstance(100L, 22L);
        ArgumentCaptor<TaskInstanceOperateParamsBO> captor =
                ArgumentCaptor.forClass(TaskInstanceOperateParamsBO.class);
        verify(taskInstanceService).claimTask(captor.capture());
        assertThat(captor.getValue().getInstanceId()).isEqualTo(100L);
        assertThat(captor.getValue().getUserId()).isEqualTo(11L);
        assertThat(captor.getValue().getOrgId()).isEqualTo(22L);
        assertThat(vo.isAutoJoinedProject()).isTrue();
    }

    @Test
    void shouldAbandonTaskWithStringifiedExpectedRevision() {
        openTaskCommandService.abandonTask(100L, 11L, 22L, 7L);

        verify(taskInstanceReadSupport).requireOrgVisibleInstance(100L, 22L);
        ArgumentCaptor<TaskInstanceAbandonParamsBO> captor =
                ArgumentCaptor.forClass(TaskInstanceAbandonParamsBO.class);
        verify(taskInstanceService).abandonTask(captor.capture());
        assertThat(captor.getValue().getInstanceId()).isEqualTo(100L);
        assertThat(captor.getValue().getUserId()).isEqualTo(11L);
        assertThat(captor.getValue().getOrgId()).isEqualTo(22L);
        assertThat(captor.getValue().isAllowAdminOverride()).isTrue();
        assertThat(captor.getValue().getExpectedRevision()).isEqualTo("7");
    }

    @Test
    void shouldSubmitTaskAndReturnLatestVersionNo() {
        Map<String, Object> values = Map.of("text", "译文");
        when(taskInstanceReadSupport.requireLatestSubmissionVersionNoForUpdate(100L)).thenReturn(3);

        OpenTaskSubmitVO vo = openTaskCommandService.submitTask(100L, 11L, 22L, values);

        verify(taskInstanceReadSupport).requireOrgVisibleInstance(100L, 22L);
        ArgumentCaptor<TaskInstanceSubmitParamsBO> captor =
                ArgumentCaptor.forClass(TaskInstanceSubmitParamsBO.class);
        verify(taskInstanceService).submitTask(captor.capture());
        assertThat(captor.getValue().getInstanceId()).isEqualTo(100L);
        assertThat(captor.getValue().getUserId()).isEqualTo(11L);
        assertThat(captor.getValue().getOrgId()).isEqualTo(22L);
        assertThat(captor.getValue().getValues()).isEqualTo(values);
        assertThat(vo.getVersionNo()).isEqualTo(3);
    }

    @Test
    void shouldDelegateAllCommandsThroughControllerWithIdempotency() {
        OpenTaskCommandController controller =
                new OpenTaskCommandController(openWriteCommandService, openTaskCommandService);
        OpenApiPrincipal principal = new OpenApiPrincipal(5L, 11L, 22L);
        when(openWriteCommandService.execute(any(), any())).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(1);
            return supplier.get();
        });
        when(taskInstanceService.claimTask(any())).thenReturn(new TaskClaimResultBO(false));
        when(taskInstanceReadSupport.requireLatestSubmissionVersionNoForUpdate(100L)).thenReturn(2);

        Object claimResult = controller.claimTask(idempotentRequest("/open/v1/tasks/100/claim"), principal, 100L);
        assertThat(claimResult).isInstanceOf(OpenTaskClaimVO.class);
        assertThat(((OpenTaskClaimVO) claimResult).isAutoJoinedProject()).isFalse();

        OpenTaskAbandonDTO abandonDto = new OpenTaskAbandonDTO();
        abandonDto.setExpectedRevision(4L);
        Object abandonResult = controller.abandonTask(
                idempotentRequest("/open/v1/tasks/100/abandon"), principal, 100L, abandonDto);
        assertThat(abandonResult).isNull();

        OpenTaskSubmitDTO submitDto = new OpenTaskSubmitDTO();
        submitDto.setValues(Map.of("k", "v"));
        Object submitResult = controller.submitTask(
                idempotentRequest("/open/v1/tasks/100/submit"), principal, 100L, submitDto);
        assertThat(submitResult).isInstanceOf(OpenTaskSubmitVO.class);
        assertThat(((OpenTaskSubmitVO) submitResult).getVersionNo()).isEqualTo(2);
    }

    private MockHttpServletRequest idempotentRequest(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setServletPath(path);
        request.addHeader(OpenApiConstants.IDEMPOTENCY_KEY_HEADER, "idem-key");
        request.setAttribute(OpenApiConstants.BODY_HASH_ATTRIBUTE, "body-hash");
        return request;
    }
}
