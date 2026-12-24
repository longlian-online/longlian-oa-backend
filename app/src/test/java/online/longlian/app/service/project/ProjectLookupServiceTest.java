package online.longlian.app.service.project;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import online.longlian.app.common.enumeration.ProjectLookupSort;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.project.ProjectLookupParamsBO;
import online.longlian.app.pojo.bo.project.ProjectLookupResultBO;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ProjectLookupServiceTest {

    static Stream<Arguments> keywordCases() {
        return Stream.of(
                Arguments.of(" 魔女!_% ", List.of("%魔女!!!_!%%")),
                Arguments.of(" 漫画 ", List.of("%漫画%", "%漫畫%")),
                Arguments.of(" 漫畫 ", List.of("%漫畫%", "%漫画%")),
                Arguments.of("   ", List.of()),
                Arguments.of(null, List.of())
        );
    }

    @ParameterizedTest
    @MethodSource("keywordCases")
    void shouldBuildVariantPatternsAndPreserveTotalOnEmptyPages(String keyword, List<String> patterns) {
        ProjectMapper mapper = mock(ProjectMapper.class);
        ProjectLookupParamsBO params = new ProjectLookupParamsBO(1L, keyword, ProjectLookupSort.RECENT_SUBMISSION,
                SortDirection.ASC, new PageParamsBO(3, 20));
        when(mapper.selectLookupPage(argThat(page -> page.getCurrent() == 3 && page.getSize() == 20),
                eq(params), eq(patterns))).thenReturn(new Page<>(3, 20, 25));

        PageResultBO<ProjectLookupResultBO> result = new ProjectLookupService(mapper).lookup(params);

        assertThat(result.getTotal()).isEqualTo(25L);
        assertThat(result.getList()).isEmpty();
    }
}
