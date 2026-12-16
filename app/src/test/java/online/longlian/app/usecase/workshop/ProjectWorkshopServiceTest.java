package online.longlian.app.usecase.workshop;

import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.bo.project.workshop.WorkshopListParamsBO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProjectWorkshopServiceTest {

    @Mock
    private ProjectMapper projectMapper;
    @Mock
    private WorkshopQueryBuilder workshopQueryBuilder;
    @Mock
    private WorkshopAssembler workshopAssembler;
    @Mock
    private WorkshopProjectHandler workshopProjectHandler;

    private ProjectWorkshopService service;

    @BeforeEach
    void setUp() {
        service = new ProjectWorkshopService(
                projectMapper,
                workshopQueryBuilder,
                workshopAssembler,
                workshopProjectHandler);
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

    private WorkshopListParamsBO buildListParams(String projectType) {
        return WorkshopListParamsBO.builder()
                .userId(2L)
                .orgId(1L)
                .projectType(projectType)
                .page(new PageParamsBO(1, 10))
                .build();
    }
}
