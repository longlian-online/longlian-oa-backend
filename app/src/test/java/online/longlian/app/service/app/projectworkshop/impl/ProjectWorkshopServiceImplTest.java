package online.longlian.app.service.app.projectworkshop.impl;

import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.mapper.TaskTemplateMapper;
import online.longlian.app.mapper.TaskTemplateNodeMapper;
import online.longlian.app.pojo.bo.project.workshop.WorkshopListParamsBO;
import online.longlian.app.pojo.bo.workflow.template.option.WorkshopTaskTemplateCreateParamsBO;
import online.longlian.app.pojo.bo.workflow.template.option.WorkshopTaskTemplateNodeCreateParamsBO;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.entity.TaskTemplateNode;
import online.longlian.app.service.workflow.basetask.BaseTaskService;
import online.longlian.app.infra.lock.LockService;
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
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProjectWorkshopServiceImplTest {

    @Mock
    private ProjectMapper projectMapper;
    @Mock
    private BaseTaskService baseTaskService;
    @Mock
    private TaskTemplateMapper taskTemplateMapper;
    @Mock
    private TaskTemplateNodeMapper taskTemplateNodeMapper;
    @Mock
    private WorkshopQueryBuilder workshopQueryBuilder;
    @Mock
    private WorkshopAssembler workshopAssembler;
    @Mock
    private WorkshopProjectHandler workshopProjectHandler;
    @Mock
    private LockService lockService;

    private ProjectWorkshopServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ProjectWorkshopServiceImpl(
                projectMapper,
                baseTaskService,
                taskTemplateMapper,
                taskTemplateNodeMapper,
                Clock.systemUTC(),
                workshopQueryBuilder,
                workshopAssembler,
                workshopProjectHandler,
                lockService);
    }

    @Test
    void getMyWorkshopList_unknownProjectType_validatesBeforeWorkshopQuery() {
        WorkshopListParamsBO params = buildListParams("不存在的类型");
        when(workshopProjectHandler.resolveTypeId(1L, "不存在的类型"))
                .thenThrow(new AppException(ResultCode.PARAM_ERROR, "企划类型不存在或已禁用"));

        assertThatThrownBy(() -> service.getMyWorkshopList(params))
                .isInstanceOfSatisfying(AppException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(ResultCode.PARAM_ERROR.getCode()));
    }

    @Test
    void createWorkshopTaskTemplate_lockedBaseTaskDisappears_rejectsWithoutNodes() {
        doThrow(new AppException(ResultCode.PARAM_ERROR)).when(baseTaskService).lockBaseTasks(eq(1L), any());
        WorkshopTaskTemplateCreateParamsBO params = WorkshopTaskTemplateCreateParamsBO.builder()
                .orgId(1L)
                .creatorId(2L)
                .name("个人流程")
                .description("说明")
                .nodes(List.of(
                        WorkshopTaskTemplateNodeCreateParamsBO.builder()
                                .baseTaskId(22L).sort(2).parallelSort(1).build(),
                        WorkshopTaskTemplateNodeCreateParamsBO.builder()
                                .baseTaskId(21L).sort(1).parallelSort(1).build()))
                .build();

        assertThatThrownBy(() -> service.createWorkshopTaskTemplate(params))
                .isInstanceOfSatisfying(AppException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo(ResultCode.PARAM_ERROR.getCode());
                });

        verify(taskTemplateNodeMapper, never()).insert(any(TaskTemplateNode.class));
    }

    private WorkshopListParamsBO buildListParams(String projectType) {
        return WorkshopListParamsBO.builder()
                .userId(2L)
                .orgId(1L)
                .projectType(projectType)
                .page(new PageParamsBO(1, 10))
                .build();
    }
}
