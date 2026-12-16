package online.longlian.app.service.workflow.template;

import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.TaskTemplateMapper;
import online.longlian.app.mapper.TaskTemplateNodeMapper;
import online.longlian.app.pojo.bo.workflow.template.TaskTemplateChangeStatusParamsBO;
import online.longlian.app.pojo.bo.workflow.template.TaskTemplateCreateParamsBO;
import online.longlian.app.pojo.bo.workflow.template.TaskTemplateNodeCreateParamsBO;
import online.longlian.app.pojo.entity.TaskTemplate;
import online.longlian.app.infra.lock.LockService;
import online.longlian.app.service.workflow.basetask.BaseTaskService;
import online.longlian.common.enumeration.Status;
import online.longlian.common.enumeration.TaskTemplateScope;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskTemplateServiceTest {

    @Mock
    private TaskTemplateMapper taskTemplateMapper;
    @Mock
    private BaseTaskService baseTaskService;
    @Mock
    private TaskTemplateNodeMapper taskTemplateNodeMapper;
    @Mock
    private TaskTemplateQueryBuilder taskTemplateQueryBuilder;
    @Mock
    private TaskTemplateAssembler taskTemplateAssembler;
    @Mock
    private TaskTemplateHandler taskTemplateHandler;
    @Mock
    private LockService lockService;

    private TaskTemplateService service;

    @BeforeEach
    void setUp() {
        service = new TaskTemplateService(
                taskTemplateMapper,
                baseTaskService,
                taskTemplateNodeMapper,
                Clock.systemUTC(),
                taskTemplateQueryBuilder,
                taskTemplateAssembler,
                taskTemplateHandler,
                lockService);
    }

    @Test
    void createTaskTemplate_baseTaskMissingAtLock_rejectsWithoutNodeChanges() {
        doThrow(new AppException(ResultCode.PARAM_ERROR)).when(baseTaskService).lockBaseTasks(eq(1L), any());

        assertThatThrownBy(() -> service.createTaskTemplate(TaskTemplateCreateParamsBO.builder()
                .orgId(1L)
                .creatorId(3L)
                .name("组织模板")
                .description("说明")
                .nodes(List.of(node(20L, 1), node(10L, 2)))
                .build()))
                .isInstanceOfSatisfying(AppException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo(ResultCode.PARAM_ERROR.getCode());
                });

        verifyNoInteractions(taskTemplateNodeMapper);
    }

    @Test
    void changeTaskTemplateStatus_otherOrganization_rejectsWithoutUpdate() {
        when(taskTemplateMapper.selectById(8L)).thenReturn(TaskTemplate.builder()
                .id(8L).orgId(2L).scope(TaskTemplateScope.ORGANIZATION).status(Status.ENABLED).build());

        assertThatThrownBy(() -> service.changeTaskTemplateStatus(TaskTemplateChangeStatusParamsBO.builder()
                .templateId(8L).orgId(1L).status(Status.DISABLED).build()))
                .isInstanceOfSatisfying(AppException.class, ex ->
                        assertThat(ex.getCode()).isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));

        verify(taskTemplateMapper, never()).update(any(), any());
    }

    @Test
    void changeTaskTemplateStatus_personalTemplate_rejectsWithoutUpdate() {
        when(taskTemplateMapper.selectById(8L)).thenReturn(TaskTemplate.builder()
                .id(8L).orgId(1L).scope(TaskTemplateScope.PERSONAL).status(Status.ENABLED).build());

        assertThatThrownBy(() -> service.changeTaskTemplateStatus(TaskTemplateChangeStatusParamsBO.builder()
                .templateId(8L).orgId(1L).status(Status.DISABLED).build()))
                .isInstanceOfSatisfying(AppException.class, ex ->
                        assertThat(ex.getCode()).isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));

        verify(taskTemplateMapper, never()).update(any(), any());
    }

    @Test
    void getTaskTemplateDetail_disabledTemplate_rejects() {
        when(taskTemplateMapper.selectById(8L)).thenReturn(TaskTemplate.builder()
                .id(8L).orgId(1L).scope(TaskTemplateScope.ORGANIZATION).status(Status.DISABLED).build());

        assertThatThrownBy(() -> service.getTaskTemplateDetail(8L, 1L))
                .isInstanceOfSatisfying(AppException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo(ResultCode.OPERATION_FAIL.getCode());
                    assertThat(ex.getMessage()).contains("任务模板已被禁用");
                });

        verifyNoInteractions(taskTemplateAssembler);
    }

    @Test
    void getTaskTemplateDetail_personalTemplate_rejects() {
        when(taskTemplateMapper.selectById(8L)).thenReturn(TaskTemplate.builder()
                .id(8L).orgId(1L).scope(TaskTemplateScope.PERSONAL).status(Status.ENABLED).build());

        assertThatThrownBy(() -> service.getTaskTemplateDetail(8L, 1L))
                .isInstanceOfSatisfying(AppException.class, ex ->
                        assertThat(ex.getCode()).isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));

        verifyNoInteractions(taskTemplateAssembler);
    }

    @Test
    void shouldRejectDetailAccessFromWrongOrg() {
        when(taskTemplateMapper.selectById(10L))
                .thenReturn(TaskTemplate.builder().id(10L).orgId(2L).scope(TaskTemplateScope.ORGANIZATION).build());
        assertThatThrownBy(() -> service.getTaskTemplateDetail(10L, 1L))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());
    }

    @Test
    void shouldResolveEnabledPresetTemplateAndFilterDisabledOrMissing() {
        assertThat(service.findEnabledPresetTemplate(null, 1L, 10L)).isNull();
        assertThat(service.findEnabledPresetTemplate(0L, 1L, 10L)).isNull();

        when(taskTemplateMapper.selectById(8L)).thenReturn(null);
        assertThat(service.findEnabledPresetTemplate(8L, 1L, 10L)).isNull();

        when(taskTemplateMapper.selectById(8L)).thenReturn(TaskTemplate.builder()
                .id(8L).orgId(2L).scope(TaskTemplateScope.ORGANIZATION).status(Status.ENABLED).build());
        assertThat(service.findEnabledPresetTemplate(8L, 1L, 10L)).isNull();

        when(taskTemplateMapper.selectById(8L)).thenReturn(TaskTemplate.builder()
                .id(8L).orgId(1L).scope(TaskTemplateScope.ORGANIZATION).status(Status.DISABLED).build());
        assertThat(service.findEnabledPresetTemplate(8L, 1L, 10L)).isNull();

        when(taskTemplateMapper.selectById(8L)).thenReturn(TaskTemplate.builder()
                .id(8L).orgId(1L).name("标准模板").status(Status.ENABLED)
                .scope(TaskTemplateScope.ORGANIZATION).creatorId(99L).build());
        var orgSummary = service.findEnabledPresetTemplate(8L, 1L, 10L);
        assertThat(orgSummary.id()).isEqualTo(8L);
        assertThat(orgSummary.usableByViewer()).isTrue();

        when(taskTemplateMapper.selectById(9L)).thenReturn(TaskTemplate.builder()
                .id(9L).orgId(1L).name("废弃个人模板").status(Status.ENABLED)
                .scope(TaskTemplateScope.PERSONAL).creatorId(10L).build());
        assertThat(service.findEnabledPresetTemplate(9L, 1L, 10L)).isNull();
        assertThat(service.findEnabledPresetTemplate(9L, 1L, 11L)).isNull();
    }

    @Test
    void shouldValidateAssignablePresetTemplateRules() {
        service.requireAssignablePresetTemplate(null, 1L, 10L, null);

        when(taskTemplateMapper.selectById(8L)).thenReturn(null);
        assertThatThrownBy(() -> service.requireAssignablePresetTemplate(8L, 1L, 10L, null))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        when(taskTemplateMapper.selectById(8L)).thenReturn(TaskTemplate.builder()
                .id(8L).orgId(1L).scope(TaskTemplateScope.ORGANIZATION).status(Status.DISABLED).build());
        assertThatThrownBy(() -> service.requireAssignablePresetTemplate(8L, 1L, 10L, 8L))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        when(taskTemplateMapper.selectById(8L)).thenReturn(TaskTemplate.builder()
                .id(8L).orgId(2L).scope(TaskTemplateScope.ORGANIZATION).status(Status.ENABLED).build());
        assertThatThrownBy(() -> service.requireAssignablePresetTemplate(8L, 1L, 10L, null))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        when(taskTemplateMapper.selectById(8L)).thenReturn(TaskTemplate.builder()
                .id(8L).orgId(1L).status(Status.ENABLED)
                .scope(TaskTemplateScope.ORGANIZATION).creatorId(99L).build());
        service.requireAssignablePresetTemplate(8L, 1L, 10L, null);

        when(taskTemplateMapper.selectById(9L)).thenReturn(TaskTemplate.builder()
                .id(9L).orgId(1L).status(Status.ENABLED)
                .scope(TaskTemplateScope.PERSONAL).creatorId(99L).build());
        assertThatThrownBy(() -> service.requireAssignablePresetTemplate(9L, 1L, 99L, null))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());
        assertThatThrownBy(() -> service.requireAssignablePresetTemplate(9L, 1L, 10L, 9L))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());

        when(taskTemplateMapper.selectById(10L)).thenReturn(TaskTemplate.builder()
                .id(10L).orgId(1L).status(Status.ENABLED).scope(null).build());
        assertThatThrownBy(() -> service.requireAssignablePresetTemplate(10L, 1L, 10L, null))
                .isInstanceOf(AppException.class)
                .extracting("code").isEqualTo(ResultCode.PARAM_ERROR.getCode());
    }

    private static TaskTemplateNodeCreateParamsBO node(Long baseTaskId, int sort) {
        return TaskTemplateNodeCreateParamsBO.builder()
                .baseTaskId(baseTaskId)
                .sort(sort)
                .parallelSort(1)
                .build();
    }
}
