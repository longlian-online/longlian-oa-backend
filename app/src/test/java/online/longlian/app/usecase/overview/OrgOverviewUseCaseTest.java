package online.longlian.app.usecase.overview;

import online.longlian.app.common.enumeration.OrgOverviewMemberLoadState;
import online.longlian.app.common.enumeration.OrgOverviewMemberSortBy;
import online.longlian.app.mapper.OrgOverviewMapper;
import online.longlian.app.mapper.TaskInstanceMapper;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.bo.common.UserSummaryBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.ActiveFlowNodeRowBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.BaseTaskOptionRowBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.BaseTaskResultBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.CompletedTaskRowBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.EnabledMemberRowBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.ItemPeriodRowBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.MemberListQueryBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.MemberPageResultBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.OptionRowBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.OverviewQueryBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.SummaryResultBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.UserFixedCountRowBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.TaskInstanceLatestRejectionBO;
import online.longlian.app.service.user.UserSummaryResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrgOverviewUseCaseTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 6, 15, 12, 0);
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE);

    @Mock
    private OrgOverviewMapper orgOverviewMapper;
    @Mock
    private TaskInstanceMapper taskInstanceMapper;
    @Mock
    private UserSummaryResolver userSummaryResolver;

    private OrgOverviewUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new OrgOverviewUseCase(orgOverviewMapper, taskInstanceMapper, userSummaryResolver, FIXED_CLOCK);
    }

    @Test
    void shouldAggregateSummaryMetricsAndTrend() {
        LocalDate start = LocalDate.of(2026, 6, 9);
        LocalDate end = LocalDate.of(2026, 6, 15);
        when(orgOverviewMapper.selectItemsInPeriod(eq(10L), eq(null), any(), any())).thenReturn(List.of(
                new ItemPeriodRowBO(1L, 100L, 2, NOW.minusDays(4), NOW.minusDays(1)),
                new ItemPeriodRowBO(2L, 100L, 1, NOW.minusDays(2), null),
                new ItemPeriodRowBO(3L, 101L, 2, NOW.minusDays(10), NOW.minusDays(2))));
        when(orgOverviewMapper.selectCompletedTasksInPeriod(eq(10L), eq(null), any(), any())).thenReturn(List.of(
                new CompletedTaskRowBO(11L, 1L, 100L, 20L, "翻译", 1, 101L, NOW.minusDays(3), NOW.minusDays(2), NOW.minusDays(4)),
                new CompletedTaskRowBO(12L, 3L, 101L, 21L, "校对", 1, 102L, NOW.minusDays(3), NOW.minusDays(1), NOW.minusDays(5)),
                new CompletedTaskRowBO(13L, 3L, 101L, 21L, "校对", 1, 999L, NOW.minusDays(3), NOW.minusDays(1), NOW.minusDays(5))));
        when(orgOverviewMapper.selectRejectedInstanceIds(List.of(11L, 12L, 13L))).thenReturn(List.of(12L));
        when(orgOverviewMapper.selectEnabledOrgMembers(10L)).thenReturn(List.of(
                new EnabledMemberRowBO(1L, 101L, NOW.minusDays(2)),
                new EnabledMemberRowBO(2L, 102L, NOW.minusDays(1)),
                new EnabledMemberRowBO(3L, 103L, null)));
        when(orgOverviewMapper.selectOrgProjectTypeOptions(10L)).thenReturn(List.of(
                new OptionRowBO(5L, "漫画")));
        when(orgOverviewMapper.selectActiveFlowNodes(10L, null)).thenReturn(List.of(
                new ActiveFlowNodeRowBO(21L, 2L, 100L, 1L, 20L, 1, 1, 1, 1, null, null, null, NOW.minusDays(2), NOW.minusDays(2)),
                new ActiveFlowNodeRowBO(22L, 2L, 100L, 2L, 21L, 1, 2, 1, 1, 101L, NOW.minusDays(8), null, NOW.minusDays(9), NOW.minusDays(8))));
        when(taskInstanceMapper.selectLatestRejectedAtByInstanceIds(List.of(22L))).thenReturn(List.of());

        SummaryResultBO summary = useCase.getSummary(new OverviewQueryBO(10L, start, end, null));

        assertThat(summary.days()).isEqualTo(7);
        assertThat(summary.createdItemCount()).isEqualTo(2);
        assertThat(summary.completedItemCount()).isEqualTo(2);
        assertThat(summary.avgItemCompletionDays()).isEqualTo(5.5);
        assertThat(summary.completedTaskCount()).isEqualTo(3);
        assertThat(summary.touchedProjectCount()).isEqualTo(2);
        assertThat(summary.firstPassRate()).isEqualTo(67);
        assertThat(summary.unclaimedSlotCount()).isEqualTo(1);
        assertThat(summary.staleOver7DaysCount()).isEqualTo(1);
        assertThat(summary.activeMemberCount()).isEqualTo(2); // user 999 not enabled
        assertThat(summary.enabledMemberCount()).isEqualTo(3);
        assertThat(summary.trend()).hasSize(7);
        assertThat(summary.projectTypes()).hasSize(1);
    }

    @Test
    void shouldListBaseTasksWithSingleContributorFlag() {
        when(orgOverviewMapper.selectEnabledBaseTasks(10L)).thenReturn(List.of(
                new BaseTaskOptionRowBO(20L, "翻译", "Languages"),
                new BaseTaskOptionRowBO(21L, "嵌字", "Type")));
        when(orgOverviewMapper.selectCompletedTasksInPeriod(eq(10L), eq(null), any(), any())).thenReturn(List.of(
                new CompletedTaskRowBO(11L, 1L, 100L, 20L, "翻译", 1, 101L, NOW.minusDays(2), NOW, NOW.minusDays(3)),
                new CompletedTaskRowBO(12L, 2L, 100L, 20L, "翻译", 1, 101L, NOW.minusDays(1), NOW, NOW.minusDays(2))));
        when(orgOverviewMapper.selectRejectedInstanceIds(List.of(11L, 12L))).thenReturn(List.of());
        when(orgOverviewMapper.selectItemStageCompletedTimes(List.of(1L, 2L))).thenReturn(List.of());
        when(orgOverviewMapper.selectActiveFlowNodes(10L, null)).thenReturn(List.of(
                new ActiveFlowNodeRowBO(30L, 3L, 100L, 1L, 21L, 1, 1, 1, 1, null, null, null, NOW.minusDays(1), NOW.minusDays(1))));

        List<BaseTaskResultBO> list = useCase.listBaseTasks(new OverviewQueryBO(10L, null, null, null));

        assertThat(list).hasSize(2);
        assertThat(list.get(0).baseTaskId()).isEqualTo(20L);
        assertThat(list.get(0).activeMemberCount()).isEqualTo(1);
        assertThat(list.get(0).singleContributor()).isTrue();
        assertThat(list.get(0).completedCount()).isEqualTo(2);
        assertThat(list.get(0).medianDurationDays()).isEqualTo(1.5);
        assertThat(list.get(0).firstPassRate()).isEqualTo(100);

        assertThat(list.get(1).baseTaskId()).isEqualTo(21L);
        assertThat(list.get(1).unclaimedCount()).isEqualTo(1);
        assertThat(list.get(1).singleContributor()).isFalse();
        assertThat(list.get(1).medianDurationDays()).isNull();
    }

    @Test
    void shouldFilterSortAndPaginateMembersByObjectiveStates() {
        when(orgOverviewMapper.selectEnabledOrgMembers(10L)).thenReturn(List.of(
                new EnabledMemberRowBO(1L, 101L, NOW.minusDays(1)),
                new EnabledMemberRowBO(2L, 102L, NOW.minusDays(5)),
                new EnabledMemberRowBO(3L, 103L, null)));
        when(userSummaryResolver.resolveByIds(List.of(101L, 102L, 103L))).thenReturn(Map.of(
                101L, new UserSummaryBO(101L, "alice", "小爱", "alice@example.com", 1L, "https://cdn/a.png"),
                102L, new UserSummaryBO(102L, "bob", "阿波", "bob@example.com", null, null),
                103L, new UserSummaryBO(103L, "charlie", "", "charlie@example.com", null, null)));
        when(orgOverviewMapper.selectCompletedTasksInPeriod(eq(10L), eq(null), any(), any())).thenReturn(List.of(
                new CompletedTaskRowBO(11L, 1L, 100L, 20L, "翻译", 1, 101L, NOW.minusDays(2), NOW.minusDays(1), NOW.minusDays(3)),
                new CompletedTaskRowBO(12L, 2L, 100L, 21L, "校对", 1, 102L, NOW.minusDays(6), NOW.minusDays(5), NOW.minusDays(7)),
                new CompletedTaskRowBO(13L, 3L, 100L, 21L, "校对", 1, 102L, NOW.minusDays(6), NOW.minusDays(5), NOW.minusDays(7))));
        when(orgOverviewMapper.selectActiveFlowNodes(10L, null)).thenReturn(List.of(
                // User 101 has 1 submittable task (stale 4d)
                new ActiveFlowNodeRowBO(31L, 10L, 100L, 1L, 20L, 1, 2, 1, 1, 101L, NOW.minusDays(4), null, NOW.minusDays(5), NOW.minusDays(4)),
                // User 102 has 1 waiting task on stage 2
                new ActiveFlowNodeRowBO(32L, 10L, 100L, 2L, 21L, 2, 2, 1, 1, 102L, NOW.minusDays(3), null, NOW.minusDays(5), NOW.minusDays(3))));
        when(taskInstanceMapper.selectLatestRejectedAtByInstanceIds(List.of(31L, 32L))).thenReturn(List.of());
        when(orgOverviewMapper.selectFixedAssignmentCountsByUser(10L, null)).thenReturn(List.of(
                new UserFixedCountRowBO(101L, 2)));

        // All members sorted by completed desc
        MemberPageResultBO allByCompleted = useCase.listMembers(new MemberListQueryBO(
                10L, null, null, null, null, OrgOverviewMemberLoadState.ALL, null,
                OrgOverviewMemberSortBy.COMPLETED_DESC, new PageParamsBO(1, 20)));
        assertThat(allByCompleted.counts().allCount()).isEqualTo(3);
        assertThat(allByCompleted.counts().submittableCount()).isEqualTo(1);
        assertThat(allByCompleted.counts().waitingOnlyCount()).isEqualTo(1);
        assertThat(allByCompleted.counts().idleCount()).isEqualTo(1);
        assertThat(allByCompleted.list()).extracting(r -> r.userId()).containsExactly(102L, 101L, 103L);
        assertThat(allByCompleted.list().get(1).fixedAssignmentCount()).isEqualTo(2);
        assertThat(allByCompleted.list().get(2).nickname()).isEqualTo("charlie");

        // Filter by WAITING_ONLY + baseTaskId 21L
        MemberPageResultBO waitingOnly = useCase.listMembers(new MemberListQueryBO(
                10L, null, null, null, 21L, OrgOverviewMemberLoadState.WAITING_ONLY, "波",
                OrgOverviewMemberSortBy.SUBMITTABLE_DESC, new PageParamsBO(1, 20)));
        assertThat(waitingOnly.total()).isEqualTo(1L);
        assertThat(waitingOnly.list().get(0).userId()).isEqualTo(102L);
        assertThat(waitingOnly.list().get(0).taskBreakdown()).hasSize(1);
        assertThat(waitingOnly.list().get(0).taskBreakdown().get(0).count()).isEqualTo(2);

        // Sort by STALE_DESC, RECENT_DESC, default(null) + username keyword match + no match + null page
        MemberPageResultBO byStale = useCase.listMembers(new MemberListQueryBO(
                10L, null, null, null, null, null, "alice",
                OrgOverviewMemberSortBy.STALE_DESC, null));
        assertThat(byStale.list()).extracting(r -> r.userId()).containsExactly(101L);

        MemberPageResultBO byRecent = useCase.listMembers(new MemberListQueryBO(
                10L, null, null, null, null, OrgOverviewMemberLoadState.ALL, null,
                OrgOverviewMemberSortBy.RECENT_DESC, new PageParamsBO(0, 0)));
        assertThat(byRecent.list()).extracting(r -> r.userId()).containsExactly(101L, 102L, 103L);

        MemberPageResultBO noMatch = useCase.listMembers(new MemberListQueryBO(
                10L, null, null, null, null, OrgOverviewMemberLoadState.IDLE, "nobody",
                null, new PageParamsBO(1, 10)));
        assertThat(noMatch.total()).isZero();
        assertThat(noMatch.list()).isEmpty();
    }

    @Test
    void shouldHandleEmptyOrgAndRejectionMergeGracefully() {
        when(orgOverviewMapper.selectItemsInPeriod(eq(10L), eq(null), any(), any())).thenReturn(null);
        when(orgOverviewMapper.selectCompletedTasksInPeriod(eq(10L), eq(null), any(), any())).thenReturn(List.of());
        when(orgOverviewMapper.selectEnabledOrgMembers(10L)).thenReturn(List.of());
        when(orgOverviewMapper.selectOrgProjectTypeOptions(10L)).thenReturn(List.of());
        when(orgOverviewMapper.selectActiveFlowNodes(10L, null)).thenReturn(List.of());

        SummaryResultBO emptySummary = useCase.getSummary(new OverviewQueryBO(10L, null, null, null));
        assertThat(emptySummary.avgItemCompletionDays()).isNull();
        assertThat(emptySummary.firstPassRate()).isNull();
        assertThat(emptySummary.enabledMemberCount()).isZero();

        when(orgOverviewMapper.selectEnabledBaseTasks(10L)).thenReturn(List.of());
        assertThat(useCase.listBaseTasks(new OverviewQueryBO(10L, null, null, null))).isEmpty();

        MemberPageResultBO emptyMembers = useCase.listMembers(new MemberListQueryBO(
                10L, null, null, null, null, null, null, null, null));
        assertThat(emptyMembers.total()).isZero();
        assertThat(emptyMembers.list()).isEmpty();

        // Missing userSummary skipped & duplicate rejection timestamps merged keeping latest
        when(orgOverviewMapper.selectEnabledOrgMembers(10L)).thenReturn(List.of(
                new EnabledMemberRowBO(1L, 101L, NOW),
                new EnabledMemberRowBO(2L, 102L, null)));
        when(userSummaryResolver.resolveByIds(List.of(101L, 102L))).thenReturn(Map.of(
                101L, new UserSummaryBO(101L, "alice", "小爱", "a@e.com", null, null)));
        when(orgOverviewMapper.selectCompletedTasksInPeriod(eq(10L), eq(null), any(), any())).thenReturn(List.of(
                new CompletedTaskRowBO(1L, 1L, 100L, null, "未知", 1, 101L, NOW.minusDays(2), NOW, NOW.minusDays(3))));
        when(orgOverviewMapper.selectActiveFlowNodes(10L, null)).thenReturn(List.of(
                new ActiveFlowNodeRowBO(41L, 10L, 100L, 1L, 20L, 1, 2, 1, 1, 101L, NOW.minusDays(9), null, NOW.minusDays(10), NOW.minusDays(9))));
        TaskInstanceLatestRejectionBO r1 = new TaskInstanceLatestRejectionBO();
        r1.setTaskInstanceId(41L);
        r1.setLatestRejectedAt(NOW.minusDays(5));
        TaskInstanceLatestRejectionBO r2 = new TaskInstanceLatestRejectionBO();
        r2.setTaskInstanceId(41L);
        r2.setLatestRejectedAt(NOW.minusDays(1));
        TaskInstanceLatestRejectionBO rNull = new TaskInstanceLatestRejectionBO();
        when(taskInstanceMapper.selectLatestRejectedAtByInstanceIds(List.of(41L))).thenReturn(List.of(r1, r2, rNull));
        when(orgOverviewMapper.selectFixedAssignmentCountsByUser(10L, null)).thenReturn(List.of());

        MemberPageResultBO merged = useCase.listMembers(new MemberListQueryBO(
                10L, null, null, null, null, OrgOverviewMemberLoadState.ALL, null,
                OrgOverviewMemberSortBy.SUBMITTABLE_DESC, new PageParamsBO(1, 20)));
        assertThat(merged.total()).isEqualTo(1L);
        assertThat(merged.list().get(0).maxStaleDays()).isEqualTo(1);
    }
}
