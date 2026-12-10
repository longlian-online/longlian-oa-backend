package online.longlian.app.usecase.overview;

import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.ActiveFlowNodeRowBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.CompletedTaskRowBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.ItemStageCompletedTimeBO;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * 协作概况纯计算分析器：统一执行阶段解锁推导、停留时长、工种 P50 耗时与一次完成率计算。
 * 阶段解锁与停留起算点口径与 {@code WorkshopBlockerAssembler} / {@code ClaimedTaskLoadService} 保持一致。
 */
final class OrgOverviewFlowAnalyzer {

    private static final int STATUS_PENDING = 1;
    private static final int STATUS_CLAIMED = 2;
    private static final int STATUS_COMPLETED = 3;
    private static final int PROJECT_IN_PROGRESS = 1;
    private static final int ITEM_IN_PROGRESS = 1;

    static final MemberLiveStats EMPTY_MEMBER_LIVE = new MemberLiveStats(0, 0, null, Set.of());
    static final FlowSnapshot EMPTY_SNAPSHOT = new FlowSnapshot(0, 0, Map.of(), Map.of(), Map.of(), Map.of());

    private OrgOverviewFlowAnalyzer() {
    }

    static FlowSnapshot analyzeActiveFlows(
            List<ActiveFlowNodeRowBO> rows,
            Map<Long, LocalDateTime> latestRejectedAtByInstance,
            LocalDateTime now) {
        if (rows == null || rows.isEmpty()) {
            return EMPTY_SNAPSHOT;
        }

        SnapshotAccumulator acc = new SnapshotAccumulator();
        Map<Long, List<ActiveFlowNodeRowBO>> rowsByItem = rows.stream()
                .collect(Collectors.groupingBy(
                        ActiveFlowNodeRowBO::getItemId, LinkedHashMap::new, Collectors.toList()));

        for (List<ActiveFlowNodeRowBO> itemRows : rowsByItem.values()) {
            accumulateItemFlows(acc, itemRows, latestRejectedAtByInstance, now);
        }
        return acc.toSnapshot();
    }

    private static void accumulateItemFlows(
            SnapshotAccumulator acc,
            List<ActiveFlowNodeRowBO> itemRows,
            Map<Long, LocalDateTime> latestRejectedAtByInstance,
            LocalDateTime now) {
        TreeMap<Integer, List<ActiveFlowNodeRowBO>> stages = itemRows.stream()
                .collect(Collectors.groupingBy(
                        row -> row.getStageSort() == null ? 0 : row.getStageSort(),
                        TreeMap::new,
                        Collectors.toList()));
        List<Integer> stageSorts = new ArrayList<>(stages.keySet());
        Integer firstIncompleteSort = findFirstIncompleteStage(stages);
        boolean activeProjectAndItem = isActiveProjectAndItem(itemRows.get(0));

        for (int idx = 0; idx < stageSorts.size(); idx++) {
            Integer sort = stageSorts.get(idx);
            boolean isCurrentStage = activeProjectAndItem && Objects.equals(sort, firstIncompleteSort);
            boolean unlocked = firstIncompleteSort == null || sort <= firstIncompleteSort;
            LocalDateTime stageUnlockedAt = unlocked
                    ? resolveStageUnlockedAt(idx, stageSorts, stages, now)
                    : null;

            for (ActiveFlowNodeRowBO row : stages.get(sort)) {
                accumulateNode(acc, row, unlocked, isCurrentStage, stageUnlockedAt, latestRejectedAtByInstance, now);
            }
        }
    }

    private static void accumulateNode(
            SnapshotAccumulator acc,
            ActiveFlowNodeRowBO row,
            boolean unlocked,
            boolean isCurrentStage,
            LocalDateTime stageUnlockedAt,
            Map<Long, LocalDateTime> latestRejectedAtByInstance,
            LocalDateTime now) {
        int status = row.getStatus() == null ? 0 : row.getStatus();
        if (status == STATUS_PENDING && row.getAssigneeId() == null) {
            if (isCurrentStage) {
                acc.recordUnclaimed(row.getBaseTaskId());
            }
            return;
        }
        if (status != STATUS_CLAIMED) {
            return;
        }

        acc.recordBaseTaskInProgress(row.getBaseTaskId(), row.getAssigneeId());
        if (row.getAssigneeId() == null) {
            return;
        }

        MemberLiveAccumulator memberAcc = acc.memberLive(row.getAssigneeId(), row.getBaseTaskId());
        if (!unlocked) {
            memberAcc.waitingCount++;
            return;
        }

        LocalDateTime lastRejected = latestRejectedAtByInstance.get(row.getInstanceId());
        LocalDateTime blockedSince = maxTime(stageUnlockedAt, row.getClaimedAt(), lastRejected);
        int staleDays = (int) (computeHours(blockedSince, now) / 24L);
        memberAcc.recordSubmittable(staleDays);
        if (isCurrentStage && staleDays >= 7) {
            acc.totalStaleOver7Days++;
        }
    }

    static Double computeMedianDurationDays(
            List<CompletedTaskRowBO> tasks,
            Map<Long, TreeMap<Integer, LocalDateTime>> stageCompletedByItem) {
        if (tasks == null || tasks.isEmpty()) {
            return null;
        }
        List<Double> durations = new ArrayList<>(tasks.size());
        for (CompletedTaskRowBO task : tasks) {
            if (task.getCompletedAt() == null) {
                continue;
            }
            LocalDateTime prevStageDone = resolvePreviousStageCompletedAt(
                    stageCompletedByItem.get(task.getItemId()), task.getStageSort());
            LocalDateTime effectiveStart = maxTime(task.getClaimedAt(), prevStageDone);
            if (effectiveStart == null) {
                effectiveStart = task.getCreatedAt();
            }
            if (effectiveStart == null || effectiveStart.isAfter(task.getCompletedAt())) {
                durations.add(0.0);
            } else {
                long minutes = Duration.between(effectiveStart, task.getCompletedAt()).toMinutes();
                durations.add(minutes / (24.0 * 60.0));
            }
        }
        if (durations.isEmpty()) {
            return null;
        }
        Collections.sort(durations);
        int n = durations.size();
        double median = (n % 2 != 0)
                ? durations.get(n / 2)
                : (durations.get(n / 2 - 1) + durations.get(n / 2)) / 2.0;
        return roundOneDecimal(median);
    }

    static Map<Long, TreeMap<Integer, LocalDateTime>> indexStageCompletedTimes(
            List<ItemStageCompletedTimeBO> rows) {
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, TreeMap<Integer, LocalDateTime>> map = new HashMap<>();
        for (ItemStageCompletedTimeBO row : rows) {
            if (row.getItemId() == null || row.getStageSort() == null || row.getMaxCompletedAt() == null) {
                continue;
            }
            map.computeIfAbsent(row.getItemId(), ignored -> new TreeMap<>())
                    .merge(row.getStageSort(), row.getMaxCompletedAt(),
                            (a, b) -> a.isAfter(b) ? a : b);
        }
        return map;
    }

    static Integer computeFirstPassRate(List<CompletedTaskRowBO> tasks, Set<Long> rejectedInstanceIds) {
        if (tasks == null || tasks.isEmpty()) {
            return null;
        }
        int firstPass = 0;
        for (CompletedTaskRowBO task : tasks) {
            if (!rejectedInstanceIds.contains(task.getInstanceId())) {
                firstPass++;
            }
        }
        return (int) Math.round(firstPass * 100.0 / tasks.size());
    }

    static double roundOneDecimal(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private static LocalDateTime resolvePreviousStageCompletedAt(
            TreeMap<Integer, LocalDateTime> stageTimes,
            Integer currentSort) {
        if (stageTimes == null || currentSort == null) {
            return null;
        }
        LocalDateTime maxPrev = null;
        for (Map.Entry<Integer, LocalDateTime> entry : stageTimes.headMap(currentSort, false).entrySet()) {
            if (maxPrev == null || entry.getValue().isAfter(maxPrev)) {
                maxPrev = entry.getValue();
            }
        }
        return maxPrev;
    }

    private static Integer findFirstIncompleteStage(TreeMap<Integer, List<ActiveFlowNodeRowBO>> stages) {
        for (Map.Entry<Integer, List<ActiveFlowNodeRowBO>> entry : stages.entrySet()) {
            boolean allDone = entry.getValue().stream()
                    .allMatch(row -> Integer.valueOf(STATUS_COMPLETED).equals(row.getStatus()));
            if (!allDone) {
                return entry.getKey();
            }
        }
        return null;
    }

    private static boolean isActiveProjectAndItem(ActiveFlowNodeRowBO row) {
        return Integer.valueOf(PROJECT_IN_PROGRESS).equals(row.getProjectStatus())
                && Integer.valueOf(ITEM_IN_PROGRESS).equals(row.getItemStatus());
    }

    private static LocalDateTime resolveStageUnlockedAt(
            int stageIndex,
            List<Integer> stageSorts,
            Map<Integer, List<ActiveFlowNodeRowBO>> stages,
            LocalDateTime fallback) {
        if (stageIndex <= 0) {
            return stages.get(stageSorts.get(0)).stream()
                    .map(ActiveFlowNodeRowBO::getCreatedAt)
                    .filter(Objects::nonNull)
                    .min(LocalDateTime::compareTo)
                    .orElse(fallback);
        }
        return stages.get(stageSorts.get(stageIndex - 1)).stream()
                .map(row -> firstNonNull(row.getCompletedAt(), row.getUpdatedAt(), row.getCreatedAt()))
                .filter(Objects::nonNull)
                .max(LocalDateTime::compareTo)
                .orElse(fallback);
    }

    private static long computeHours(LocalDateTime since, LocalDateTime now) {
        if (since == null || since.isAfter(now)) {
            return 0L;
        }
        return Duration.between(since, now).toHours();
    }

    private static LocalDateTime maxTime(LocalDateTime... candidates) {
        LocalDateTime best = null;
        for (LocalDateTime c : candidates) {
            if (c != null && (best == null || c.isAfter(best))) {
                best = c;
            }
        }
        return best;
    }

    private static LocalDateTime firstNonNull(LocalDateTime... candidates) {
        for (LocalDateTime c : candidates) {
            if (c != null) {
                return c;
            }
        }
        return null;
    }

    private static final class SnapshotAccumulator {
        int totalUnclaimed;
        int totalStaleOver7Days;
        final Map<Long, Integer> unclaimedByBaseTask = new HashMap<>();
        final Map<Long, Integer> inProgressByBaseTask = new HashMap<>();
        final Map<Long, Set<Long>> holdingUsersByBaseTask = new HashMap<>();
        final Map<Long, MemberLiveAccumulator> memberLiveMap = new HashMap<>();

        void recordUnclaimed(Long baseTaskId) {
            totalUnclaimed++;
            if (baseTaskId != null) {
                unclaimedByBaseTask.merge(baseTaskId, 1, Integer::sum);
            }
        }

        void recordBaseTaskInProgress(Long baseTaskId, Long assigneeId) {
            if (baseTaskId == null) {
                return;
            }
            inProgressByBaseTask.merge(baseTaskId, 1, Integer::sum);
            if (assigneeId != null) {
                holdingUsersByBaseTask
                        .computeIfAbsent(baseTaskId, ignored -> new HashSet<>())
                        .add(assigneeId);
            }
        }

        MemberLiveAccumulator memberLive(Long assigneeId, Long baseTaskId) {
            MemberLiveAccumulator acc = memberLiveMap.computeIfAbsent(
                    assigneeId, ignored -> new MemberLiveAccumulator());
            if (baseTaskId != null) {
                acc.activeBaseTaskIds.add(baseTaskId);
            }
            return acc;
        }

        FlowSnapshot toSnapshot() {
            Map<Long, MemberLiveStats> liveByUser = new HashMap<>(memberLiveMap.size());
            memberLiveMap.forEach((userId, acc) -> liveByUser.put(userId, acc.toStats()));
            return new FlowSnapshot(
                    totalUnclaimed,
                    totalStaleOver7Days,
                    unclaimedByBaseTask,
                    inProgressByBaseTask,
                    holdingUsersByBaseTask,
                    liveByUser);
        }
    }

    private static final class MemberLiveAccumulator {
        int submittableCount;
        int waitingCount;
        Integer maxStaleDays;
        final Set<Long> activeBaseTaskIds = new HashSet<>();

        void recordSubmittable(int staleDays) {
            submittableCount++;
            if (maxStaleDays == null || staleDays > maxStaleDays) {
                maxStaleDays = staleDays;
            }
        }

        MemberLiveStats toStats() {
            return new MemberLiveStats(submittableCount, waitingCount, maxStaleDays, Set.copyOf(activeBaseTaskIds));
        }
    }

    record MemberLiveStats(
            int submittableCount,
            int waitingCount,
            Integer maxStaleDays,
            Set<Long> activeBaseTaskIds
    ) {
    }

    record FlowSnapshot(
            int totalUnclaimed,
            int totalStaleOver7Days,
            Map<Long, Integer> unclaimedByBaseTask,
            Map<Long, Integer> inProgressByBaseTask,
            Map<Long, Set<Long>> holdingUsersByBaseTask,
            Map<Long, MemberLiveStats> memberLiveByUser
    ) {
    }
}
