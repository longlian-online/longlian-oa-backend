package online.longlian.app.mapper;

import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.enumeration.PlazaSortBy;
import online.longlian.app.common.enumeration.PlazaStageScope;
import online.longlian.app.pojo.bo.workflow.mytask.ClaimedTaskLoadRowBO;
import online.longlian.app.pojo.bo.workflow.mytask.MyTaskRowBO;
import online.longlian.app.pojo.bo.workflow.plaza.PlazaProjectSummaryBO;
import online.longlian.app.pojo.bo.workflow.plaza.TaskPlazaSearchParamsBO;
import online.longlian.app.pojo.bo.workflow.task.ItemStageNodeStatusBO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * TaskInstanceMapper 复杂 XML 查询数据层测试（归入 -Papi-test，复用 BaseApiTest 上下文与真实 MariaDB）。
 */
class TaskInstanceMapperTest extends BaseApiTest {

    @Autowired
    private TaskInstanceMapper taskInstanceMapper;

    @BeforeEach
    void setUpWorkflowData() {
        createUserWithOrganization(1L, "owner", "123456", "owner@example.com", 1L, 1L, "ORG_ADMIN");
        createTestUser(2L, "worker", "123456", "worker@example.com");
        createOrganizationMember(2L, 1L, 2L, "ORG_USER");
        createOrganization(2L, "另一组织");

        projectFixture().createProjectType(1L, 1L, "漫画", 1L);
        projectFixture().createProject(10L, 1L, 1L, "启用企划A", 1L);
        projectFixture().createDisabledProject(11L, 1L, 1L, "停用企划B", 1L);
        projectFixture().createProjectType(2L, 2L, "他组类型", 1L);
        projectFixture().createProject(20L, 2L, 2L, "他组企划", 1L);

        workflowFixture().createBaseTask(1L, 1L, "翻译", 1L);
        workflowFixture().createBaseTask(2L, 1L, "嵌字", 1L);

        workflowFixture().createItem(100L, 10L, "第1话", 0L, 1L);
        workflowFixture().createItemTaskFlow(1000L, 100L, 10L, 0L, "默认流程");
        workflowFixture().createItemTaskNode(1001L, 1000L, 100L, 10L, 1L, "翻译", 1, 1);
        workflowFixture().createItemTaskNode(1002L, 1000L, 100L, 10L, 2L, "嵌字", 2, 1);

        // 阶段1：已接取；阶段2：待接取（缺人）
        workflowFixture().createClaimedTaskInstance(
                5001L, 10L, 100L, 1001L, 1000L, 2L, LocalDateTime.of(2026, 11, 20, 10, 0));
        workflowFixture().createTaskInstance(5002L, 10L, 100L, 1002L, 1000L, 1);

        // 停用企划中的已接取任务（应被组织负载查询过滤）
        workflowFixture().createItem(110L, 11L, "停用项目", 0L, 1L);
        workflowFixture().createItemTaskFlow(1100L, 110L, 11L, 0L, "流程");
        workflowFixture().createItemTaskNode(1101L, 1100L, 110L, 11L, 1L, "翻译", 1, 1);
        workflowFixture().createClaimedTaskInstance(
                5101L, 11L, 110L, 1101L, 1100L, 2L, LocalDateTime.of(2026, 11, 21, 10, 0));
    }

    @Test
    void shouldSelectMyClaimedTasksScopedToEnabledProjectsInOrg() {
        List<MyTaskRowBO> rows = taskInstanceMapper.selectMyClaimedTasks(2L, 1L, true);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getInstanceId()).isEqualTo(5001L);
        assertThat(rows.get(0).getProjectId()).isEqualTo(10L);

        assertThat(taskInstanceMapper.selectMyClaimedTasks(2L, 2L, true)).isEmpty();
    }

    @Test
    void shouldSelectClaimedTasksByAssigneesExcludingDisabledProjects() {
        List<ClaimedTaskLoadRowBO> rows = taskInstanceMapper.selectClaimedTasksByAssignees(1L, List.of(2L));
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getAssigneeId()).isEqualTo(2L);
        assertThat(rows.get(0).getInstanceId()).isEqualTo(5001L);
    }

    @Test
    void shouldSelectItemStageNodeStatusesInStageOrder() {
        List<ItemStageNodeStatusBO> statuses = taskInstanceMapper.selectItemStageNodeStatuses(List.of(100L));
        assertThat(statuses).hasSize(2);
        assertThat(statuses).extracting(ItemStageNodeStatusBO::getSort).containsExactly(1, 2);
    }

    @Test
    void shouldSelectPlazaProjectSummariesCountAndKeyset() {
        TaskPlazaSearchParamsBO currentParams = TaskPlazaSearchParamsBO.builder()
                .orgId(1L)
                .stageScope(PlazaStageScope.CURRENT)
                .sortBy(PlazaSortBy.LATEST)
                .build();
        assertThat(taskInstanceMapper.selectPlazaProjectCount(currentParams)).isZero();

        TaskPlazaSearchParamsBO allParams = TaskPlazaSearchParamsBO.builder()
                .orgId(1L)
                .stageScope(PlazaStageScope.ALL)
                .sortBy(PlazaSortBy.LATEST)
                .build();
        assertThat(taskInstanceMapper.selectPlazaProjectCount(allParams)).isEqualTo(1L);

        List<PlazaProjectSummaryBO> summaries = taskInstanceMapper.selectPlazaProjectSummaries(allParams, 0, 10);
        assertThat(summaries).hasSize(1);
        assertThat(summaries.get(0).getProjectId()).isEqualTo(10L);

        List<PlazaProjectSummaryBO> keysetPage = taskInstanceMapper.selectPlazaProjectSummariesKeyset(allParams, null, null, 10);
        assertThat(keysetPage).hasSize(1);
        assertThat(keysetPage.get(0).getProjectId()).isEqualTo(10L);
    }
}
