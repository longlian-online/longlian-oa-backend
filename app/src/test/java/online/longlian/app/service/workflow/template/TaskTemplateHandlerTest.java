package online.longlian.app.service.workflow.template;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.TaskTemplateMapper;
import online.longlian.app.mapper.TaskTemplateNodeMapper;
import online.longlian.app.pojo.bo.workflow.template.TaskTemplateNodeCreateParamsBO;
import online.longlian.app.pojo.bo.workflow.template.TaskTemplateUpdateParamsBO;
import online.longlian.app.pojo.entity.TaskTemplate;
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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskTemplateHandlerTest {

    @Mock
    private TaskTemplateMapper taskTemplateMapper;
    @Mock
    private BaseTaskService baseTaskService;
    @Mock
    private TaskTemplateNodeMapper taskTemplateNodeMapper;

    private TaskTemplateHandler handler;

    @BeforeEach
    void setUp() {
        MybatisConfiguration configuration = new MybatisConfiguration();
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(configuration, ""), TaskTemplate.class);
        handler = new TaskTemplateHandler(
                taskTemplateMapper, baseTaskService, taskTemplateNodeMapper, Clock.systemUTC());
    }

    @Test
    void updateTaskTemplate_baseTaskMissingAtLock_rejectsWithoutNodeChanges() {
        when(taskTemplateMapper.selectById(8L)).thenReturn(TaskTemplate.builder()
                .id(8L)
                .orgId(1L)
                .scope(TaskTemplateScope.ORGANIZATION)
                .status(Status.ENABLED)
                .build());
        doThrow(new AppException(ResultCode.PARAM_ERROR)).when(baseTaskService).lockBaseTasks(eq(1L), any());

        assertThatThrownBy(() -> handler.updateTaskTemplate(TaskTemplateUpdateParamsBO.builder()
                .templateId(8L)
                .orgId(1L)
                .name("修订模板")
                .description("说明")
                .nodes(List.of(node(20L, 1), node(10L, 2)))
                .build()))
                .isInstanceOfSatisfying(AppException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo(ResultCode.PARAM_ERROR.getCode());
                });

        verifyNoInteractions(taskTemplateNodeMapper);
    }

    @Test
    void updateTaskTemplate_otherOrganization_rejectsWithoutNodeChanges() {
        when(taskTemplateMapper.selectById(8L)).thenReturn(TaskTemplate.builder()
                .id(8L).orgId(2L).scope(TaskTemplateScope.ORGANIZATION).status(Status.ENABLED).build());

        assertThatThrownBy(() -> handler.updateTaskTemplate(TaskTemplateUpdateParamsBO.builder()
                .templateId(8L).orgId(1L).name("修订模板").description("说明")
                .nodes(List.of(node(10L, 1))).build()))
                .isInstanceOfSatisfying(AppException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());
                    assertThat(ex.getMessage()).contains("无权操作该任务模板");
                });

        verifyNoInteractions(baseTaskService, taskTemplateNodeMapper);
    }

    @Test
    void updateTaskTemplate_personalScope_rejectsWithoutNodeChanges() {
        when(taskTemplateMapper.selectById(8L)).thenReturn(TaskTemplate.builder()
                .id(8L).orgId(1L).scope(TaskTemplateScope.PERSONAL).status(Status.ENABLED).build());

        assertThatThrownBy(() -> handler.updateTaskTemplate(TaskTemplateUpdateParamsBO.builder()
                .templateId(8L).orgId(1L).name("修订模板").description("说明")
                .nodes(List.of(node(10L, 1))).build()))
                .isInstanceOfSatisfying(AppException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());
                    assertThat(ex.getMessage()).contains("无权操作该任务模板");
                });

        verifyNoInteractions(baseTaskService, taskTemplateNodeMapper);
    }

    @Test
    void updateTaskTemplate_disabled_rejectsWithoutNodeChanges() {
        when(taskTemplateMapper.selectById(8L)).thenReturn(TaskTemplate.builder()
                .id(8L).orgId(1L).scope(TaskTemplateScope.ORGANIZATION).status(Status.DISABLED).build());

        assertThatThrownBy(() -> handler.updateTaskTemplate(TaskTemplateUpdateParamsBO.builder()
                .templateId(8L).orgId(1L).name("修订模板").description("说明")
                .nodes(List.of(node(10L, 1))).build()))
                .isInstanceOfSatisfying(AppException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo(ResultCode.OPERATION_FAIL.getCode());
                    assertThat(ex.getMessage()).contains("任务模板已被禁用");
                });

        verifyNoInteractions(baseTaskService, taskTemplateNodeMapper);
    }

    private static TaskTemplateNodeCreateParamsBO node(Long baseTaskId, int sort) {
        return TaskTemplateNodeCreateParamsBO.builder()
                .baseTaskId(baseTaskId)
                .sort(sort)
                .parallelSort(1)
                .build();
    }
}
