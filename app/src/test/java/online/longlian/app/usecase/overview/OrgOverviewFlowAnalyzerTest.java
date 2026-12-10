package online.longlian.app.usecase.overview;

import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.ActiveFlowNodeRowBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.CompletedTaskRowBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.ItemStageCompletedTimeBO;
import online.longlian.app.usecase.overview.OrgOverviewFlowAnalyzer.FlowSnapshot;
import online.longlian.app.usecase.overview.OrgOverviewFlowAnalyzer.MemberLiveStats;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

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
    void shouldExcludePredecessorWaitTimeFromMedianDuration() {
        Map<Long, TreeMap<Integer, LocalDateTime>> stageCompleted = OrgOverviewFlowAnalyzer.indexStageCompletedTimes(List.of(
                new ItemStageCompletedTimeBO(1L, 1, NOW.minusDays(2)),
                new ItemStageCompletedTimeBO(2L, 1, NOW.minusDays(1))));

        // Task 1: claimed 10d ago, stage 1 finished 2d ago, completed now -> effective duration = 2.0d
        CompletedTaskRowBO t1 = new CompletedTaskRowBO(11L, 1L, 100L, 20L, "校对", 2, 101L,
                NOW.minusDays(10), NOW, NOW.minusDays(11));
        // Task 2: claimed 12h ago (after stage 1 finished 1d ago), completed now -> effective duration = 0.5d
        CompletedTaskRowBO t2 = new CompletedTaskRowBO(12L, 2L, 100L, 20L, "校对", 2, 102L,
                NOW.minusHours(12), NOW, NOW.minusDays(5));
        // Task 3: stage 1 task, claimed 3d ago, completed now -> effective duration = 3.0d
        CompletedTaskRowBO t3 = new CompletedTaskRowBO(13L, 3L, 100L, 20L, "校对", 1, 103L,
                NOW.minusDays(3), NOW, NOW.minusDays(4));

        // Sorted: [0.5, 2.0, 3.0] -> median = 2.0
        assertThat(OrgOverviewFlowAnalyzer.computeMedianDurationDays(List.of(t1, t2, t3), stageCompleted))
                .isEqualTo(2.0);
        // Even count: [0.5, 2.0] -> median = 1.3 (1.25 rounded to 1 decimal)
        assertThat(OrgOverviewFlowAnalyzer.computeMedianDurationDays(List.of(t1, t2), stageCompleted))
                .isEqualTo(1.3);
        assertThat(OrgOverviewFlowAnalyzer.computeMedianDurationDays(List.of(), stageCompleted)).isNull();
    }

    @Test
    void shouldComputeFirstPassRate() {
        List<CompletedTaskRowBO> tasks = List.of(
                new CompletedTaskRowBO(1L, 1L, 10L, 20L, "翻译", 1, 101L, NOW.minusDays(2), NOW, NOW.minusDays(3)),
                new CompletedTaskRowBO(2L, 1L, 10L, 20L, "翻译", 1, 102L, NOW.minusDays(2), NOW, NOW.minusDays(3)),
                new CompletedTaskRowBO(3L, 2L, 10L, 20L, "翻译", 1, 103L, NOW.minusDays(2), NOW, NOW.minusDays(3)));

        assertThat(OrgOverviewFlowAnalyzer.computeFirstPassRate(tasks, Set.of(2L))).isEqualTo(67);
        assertThat(OrgOverviewFlowAnalyzer.computeFirstPassRate(List.of(), Set.of())).isNull();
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
