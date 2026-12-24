package online.longlian.app.service.project;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import online.longlian.app.common.enumeration.ProjectLookupSort;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.mapper.ProjectMapper;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.project.ProjectLookupParamsBO;
import online.longlian.app.pojo.bo.project.ProjectLookupResultBO;
import org.junit.jupiter.api.Test;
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

    @Test
    void shouldSortLookupByChinesePinyinAndSlicePages() {
        ProjectMapper mapper = mock(ProjectMapper.class);
        List<ProjectLookupResultBO> rows = List.of(
                new ProjectLookupResultBO(1L, "黑山羊", 7L, "漫画", null),
                new ProjectLookupResultBO(2L, "这份恋爱", 7L, "漫画", null),
                new ProjectLookupResultBO(3L, "傲娇主人", 8L, "动画", null));

        ProjectLookupParamsBO descPage1 = new ProjectLookupParamsBO(1L, null, ProjectLookupSort.NAME,
                SortDirection.DESC, new PageParamsBO(1, 2));
        when(mapper.selectLookupList(eq(descPage1), eq(List.of()))).thenReturn(rows);
        PageResultBO<ProjectLookupResultBO> page1 = new ProjectLookupService(mapper).lookup(descPage1);
        assertThat(page1.getTotal()).isEqualTo(3L);
        assertThat(page1.getList()).extracting(ProjectLookupResultBO::projectTitle)
                .containsExactly("这份恋爱", "黑山羊");

        ProjectLookupParamsBO ascPage2 = new ProjectLookupParamsBO(1L, null, ProjectLookupSort.NAME,
                SortDirection.ASC, new PageParamsBO(2, 2));
        when(mapper.selectLookupList(eq(ascPage2), eq(List.of()))).thenReturn(rows);
        PageResultBO<ProjectLookupResultBO> page2 = new ProjectLookupService(mapper).lookup(ascPage2);
        assertThat(page2.getTotal()).isEqualTo(3L);
        assertThat(page2.getList()).extracting(ProjectLookupResultBO::projectTitle)
                .containsExactly("这份恋爱");
    }
}
