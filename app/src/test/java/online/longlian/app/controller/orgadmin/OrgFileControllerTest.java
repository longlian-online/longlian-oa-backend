package online.longlian.app.controller.orgadmin;

import online.longlian.app.common.enumeration.OrgFileSort;
import online.longlian.app.common.enumeration.ProjectLookupSort;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.common.handler.GlobalExceptionHandler;
import online.longlian.app.common.resolver.SessionContext;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.organization.file.OrgFileEntriesResultBO;
import online.longlian.app.pojo.vo.orgadmin.OrgFileEntriesVO;
import online.longlian.app.service.project.ProjectLookupService;
import online.longlian.app.usecase.orgfile.OrgFileService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.MethodParameter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class OrgFileControllerTest {

    @Mock
    private OrgFileService orgFileService;

    @Mock
    private ProjectLookupService projectLookupService;

    @Test
    void listShouldReturnEmptyEntriesWhenServiceReturnsNullEntries() {
        OrgFileController controller = new OrgFileController(orgFileService, projectLookupService);
        when(orgFileService.list(any())).thenReturn(OrgFileEntriesResultBO.builder().entries(null).build());

        OrgFileEntriesVO vo = controller.list(new SessionContext(1L, 10L), null, null, null, null, null, null, null, null);
        assertThat(vo.getEntries()).isEmpty();
    }

    @Test
    void listShouldForwardSortParameters() throws Exception {
        when(orgFileService.list(any())).thenReturn(OrgFileEntriesResultBO.builder().entries(List.of()).total(0L).build());
        MockMvc mockMvc = buildMockMvc();

        mockMvc.perform(get("/orgadmin/files")
                        .param("typeId", "7")
                        .param("sortBy", "RECENT_SUBMISSION")
                        .param("orderDir", "DESC"))
                .andExpect(status().isOk());

        verify(orgFileService).list(argThat(params ->
                params.getOrgId().equals(10L)
                        && params.getTypeId().equals(7L)
                        && params.getSortBy() == OrgFileSort.RECENT_SUBMISSION
                        && params.getOrderDir() == SortDirection.DESC));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/orgadmin/files/projects?pageNum=",
            "/orgadmin/files/projects?pageSize=",
            "/orgadmin/files/projects?pageNum=&pageSize=",
            "/orgadmin/files/projects?sortBy=",
            "/orgadmin/files/projects?orderDir=",
            "/orgadmin/files/projects?sortBy=NAME&orderDir="
    })
    void projectsShouldRejectBlankPaginationAndSortParameters(String url) throws Exception {
        MockMvc mockMvc = buildMockMvc();

        mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(ResultCode.PARAM_ERROR.getCode()));

        verifyNoInteractions(projectLookupService);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/orgadmin/files?sortBy=INVALID",
            "/orgadmin/files?orderDir=INVALID"
    })
    void listShouldRejectInvalidSortParameters(String url) throws Exception {
        MockMvc mockMvc = buildMockMvc();

        mockMvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(ResultCode.PARAM_ERROR.getCode()));

        verifyNoInteractions(orgFileService);
    }

    @Test
    void projectsShouldUseDefaultPaginationWhenOmitted() throws Exception {
        when(projectLookupService.lookup(any())).thenReturn(new PageResultBO<>(List.of(), 0L));
        MockMvc mockMvc = buildMockMvc();

        mockMvc.perform(get("/orgadmin/files/projects"))
                .andExpect(status().isOk());

        verify(projectLookupService).lookup(argThat(params ->
                params.orgId().equals(10L)
                        && params.sortBy() == ProjectLookupSort.RECENT_SUBMISSION
                        && params.orderDir() == SortDirection.DESC
                        && params.page().getPageNum().equals(1)
                        && params.page().getPageSize().equals(20)));
    }

    @Test
    void projectsShouldDefaultOrderDirToAscWhenSortingByName() throws Exception {
        when(projectLookupService.lookup(any())).thenReturn(new PageResultBO<>(List.of(), 0L));
        MockMvc mockMvc = buildMockMvc();

        mockMvc.perform(get("/orgadmin/files/projects").param("sortBy", "NAME"))
                .andExpect(status().isOk());

        verify(projectLookupService).lookup(argThat(params ->
                params.orgId().equals(10L)
                        && params.sortBy() == ProjectLookupSort.NAME
                        && params.orderDir() == SortDirection.ASC));
    }

    private MockMvc buildMockMvc() {
        return MockMvcBuilders.standaloneSetup(new OrgFileController(orgFileService, projectLookupService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new HandlerMethodArgumentResolver() {
                    @Override
                    public boolean supportsParameter(MethodParameter parameter) {
                        return parameter.getParameterType().equals(SessionContext.class);
                    }

                    @Override
                    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                                                  NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
                        return new SessionContext(1L, 10L);
                    }
                })
                .build();
    }
}
