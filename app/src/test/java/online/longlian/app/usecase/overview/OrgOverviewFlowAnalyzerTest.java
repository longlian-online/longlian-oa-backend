package online.longlian.app.usecase.overview;

import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.ActiveFlowNodeRowBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.CompletedTaskRowBO;
import online.longlian.app.usecase.overview.OrgOverviewFlowAnalyzer.FlowSnapshot;
import online.longlian.app.usecase.overview.OrgOverviewFlowAnalyzer.MemberLiveStats;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class OrgOverviewFlowAnalyzerTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 6, 15, 12, 0);

    @Test
    void shouldClassifyUnlockedWaitingStaleAndRejectionReset() {
        // Item 1: stage 1 (completed 5d ago), stage 2 (node A pending unclaimed, node B claimed 10d ago by user 101 -> stale 5d since stage unlocked),
        // stage 3 (claimed by user 102 -> waiting because stage 2 incomplete).
        ActiveFlowNodeRowBO item1Stage1 = node(1L, 10L, 1, 3, 1, 1, 100L,
                NOW.minusDays(12), NOW.minusDays(5), NOW.minusDays(13), NOW.minusDays(5));
        ActiveFlowNodeRowBO item1Stage2Unclaimed = node(2L, 20L, 2, 1, 1, 1, null,
                null, null, NOW.minusDays(13), NOW.minusDays(13));
        ActiveFlowNodeRowBO item1Stage2Claimed = node(3L, 20L, 2, 2, 1, 1, 101L,
                NOW.minusDays(10), null, NOW.minusDays(13), NOW.minusDays(10));
        ActiveFlowNodeRowBO item1Stage3Waiting = node(4L, 30L, 3, 2, 1, 1, 102L,
                NOW.minusDays(9), null, NOW.minusDays(13), NOW.minusDays(9));

        // Item 2: stage 1 claimed 9d ago by user 101, rejected 2d ago -> stale resets to 2d (not >=7)
        ActiveFlowNodeRowBO item2Stage1Rejected = new ActiveFlowNodeRowBO(
                5L, 2L, 100L, 50L, 20L, 1, 2, 1, 1, 101L,
                NOW.minusDays(9), null, NOW.minusDays(10), NOW.minusDays(2));

        // Item 3: stage 1 claimed 8d ago by user 103, no rejection -> stale 8d (>=7)
        ActiveFlowNodeRowBO item3Stage1Stale = new ActiveFlowNodeRowBO(
                6L, 3L, 100L, 60L, 30L, 1, 2, 1, 1, 103L,
                NOW.minusDays(8), null, NOW.minusDays(9), NOW.minusDays(8));

        FlowSnapshot snapshot = OrgOverviewFlowAnalyzer.analyzeActiveFlows(
                List.of(item1Stage1, item1Stage2Unclaimed, item1Stage2Claimed, item1Stage3Waiting,
                        item2Stage1Rejected, item3Stage1Stale),
                Map.of(5L, NOW.minusDays(2)),
                NOW);

        assertThat(snapshot.totalUnclaimed()).isEqualTo(1);
        assertThat(snapshot.totalStaleOver7Days()).isEqualTo(1);
        assertThat(snapshot.unclaimedByBaseTask()).containsEntry(20L, 1);
        assertThat(snapshot.inProgressByBaseTask()).containsEntry(20L, 2).containsEntry(30L, 2);
        assertThat(snapshot.holdingUsersByBaseTask().get(20L)).containsExactlyInAnyOrder(101L);
        assertThat(snapshot.holdingUsersByBaseTask().get(30L)).containsExactlyInAnyOrder(102L, 103L);

        MemberLiveStats user101 = snapshot.memberLiveByUser().get(101L);
        assertThat(user101.submittableCount()).isEqualTo(2);
        assertThat(user101.waitingCount()).isEqualTo(0);
        assertThat(user101.maxStaleDays()).isEqualTo(5);

        MemberLiveStats user102 = snapshot.memberLiveByUser().get(102L);
        assertThat(user102.submittableCount()).isEqualTo(0);
        assertThat(user102.waitingCount()).isEqualTo(1);
        assertThat(user102.maxStaleDays()).isNull();

        MemberLiveStats user103 = snapshot.memberLiveByUser().get(103L);
        assertThat(user103.submittableCount()).isEqualTo(1);
        assertThat(user103.maxStaleDays()).isEqualTo(8);
    }

    @Test
    void shouldComputeFirstPassRate() {
        List<CompletedTaskRowBO> tasks = List.of(
                new CompletedTaskRowBO(1L, 1L, 10L, 20L, "翻译", 1, 101L, NOW.minusDays(2), NOW, NOW.minusDays(3)),
                new CompletedTaskRowBO(2L, 1L, 10L, 20L, "翻译", 1, 102L, NOW.minusDays(2), NOW, NOW.minusDays(3)),
                new CompletedTaskRowBO(3L, 2L, 10L, 20L, "翻译", 1, 103L, NOW.minusDays(2), NOW, NOW.minusDays(3)));

        assertThat(OrgOverviewFlowAnalyzer.computeFirstPassRate(tasks, Set.of(2L))).isEqualTo(67);
        assertThat(OrgOverviewFlowAnalyzer.computeFirstPassRate(List.of(), Set.of())).isNull();
        assertThat(OrgOverviewFlowAnalyzer.computeFirstPassRate(null, Set.of())).isNull();
    }

    @Test
    void shouldHandleEmptyAndEdgeCaseFlowSnapshots() {
        assertThat(OrgOverviewFlowAnalyzer.analyzeActiveFlows(null, Map.of(), NOW))
                .isSameAs(OrgOverviewFlowAnalyzer.EMPTY_SNAPSHOT);
        assertThat(OrgOverviewFlowAnalyzer.analyzeActiveFlows(List.of(), Map.of(), NOW))
                .isSameAs(OrgOverviewFlowAnalyzer.EMPTY_SNAPSHOT);

        // Item 10: completed stage 1 only (all done -> firstIncompleteSort == null), stage 2 claimed without assignee
        // Item 11: inactive project (projectStatus=2) with unclaimed pending node & claimed node without baseTaskId & future claimedAt
        ActiveFlowNodeRowBO allDone = new ActiveFlowNodeRowBO(
                10L, 10L, 100L, 10L, 20L, null, 3, 1, 1, 101L, NOW.minusDays(2), NOW.minusDays(1), null, null);
        ActiveFlowNodeRowBO inactivePending = new ActiveFlowNodeRowBO(
                11L, 11L, 100L, 11L, null, 1, 1, 2, 1, null, null, null, NOW.minusDays(2), null);
        ActiveFlowNodeRowBO pendingWithAssignee = new ActiveFlowNodeRowBO(
                12L, 11L, 100L, 12L, 20L, 1, 1, 1, 2, 101L, null, null, NOW.minusDays(2), null);
        ActiveFlowNodeRowBO claimedNoAssignee = new ActiveFlowNodeRowBO(
                13L, 11L, 100L, 13L, null, 1, 2, 1, 1, null, null, null, null, null);
        ActiveFlowNodeRowBO claimedFuture = new ActiveFlowNodeRowBO(
                14L, 11L, 100L, 14L, null, 1, 2, 1, 1, 105L, NOW.plusHours(3), null, null, null);
        ActiveFlowNodeRowBO unknownStatus = new ActiveFlowNodeRowBO(
                15L, 11L, 100L, 15L, 20L, 1, null, 1, 1, null, null, null, null, null);
        // Item 12: stage 1 completed with all timestamps null -> firstNonNull returns null, stage 2 falls back to NOW
        ActiveFlowNodeRowBO item12Stage1NoTimestamps = new ActiveFlowNodeRowBO(
                16L, 12L, 100L, 16L, 20L, 1, 3, 1, 1, 101L, null, null, null, null);
        ActiveFlowNodeRowBO item12Stage2Claimed = new ActiveFlowNodeRowBO(
                17L, 12L, 100L, 17L, 21L, 2, 2, 1, 1, 106L, NOW.minusDays(5), null, NOW.minusDays(6), null);
        // Item 13: stage 1 completed with null completedAt -> firstNonNull falls back to updatedAt (3d ago)
        ActiveFlowNodeRowBO item13Stage1UpdatedFallback = new ActiveFlowNodeRowBO(
                18L, 13L, 100L, 18L, 20L, 1, 3, 1, 1, 101L, null, null, NOW.minusDays(6), NOW.minusDays(3));
        ActiveFlowNodeRowBO item13Stage2Claimed = new ActiveFlowNodeRowBO(
                19L, 13L, 100L, 19L, 21L, 2, 2, 1, 1, 107L, NOW.minusDays(6), null, NOW.minusDays(6), null);

        FlowSnapshot snap = OrgOverviewFlowAnalyzer.analyzeActiveFlows(
                List.of(allDone, inactivePending, pendingWithAssignee, claimedNoAssignee, claimedFuture, unknownStatus,
                        item12Stage1NoTimestamps, item12Stage2Claimed,
                        item13Stage1UpdatedFallback, item13Stage2Claimed),
                Map.of(),
                NOW);
        assertThat(snap.totalUnclaimed()).isEqualTo(0);
        assertThat(snap.memberLiveByUser().get(105L).maxStaleDays()).isEqualTo(0);
        assertThat(snap.memberLiveByUser().get(106L).maxStaleDays()).isEqualTo(0);
        assertThat(snap.memberLiveByUser().get(107L).maxStaleDays()).isEqualTo(3);
    }

    private static ActiveFlowNodeRowBO node(
            Long instanceId, Long baseTaskId, Integer stageSort, Integer status,
            Integer projectStatus, Integer itemStatus, Long assigneeId,
            LocalDateTime claimedAt, LocalDateTime completedAt, LocalDateTime createdAt, LocalDateTime updatedAt) {
        return new ActiveFlowNodeRowBO(
                instanceId, 1L, 100L, instanceId * 10, baseTaskId, stageSort,
                status, projectStatus, itemStatus, assigneeId, claimedAt, completedAt, createdAt, updatedAt);
    }
}
