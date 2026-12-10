package online.longlian.app.usecase.overview;

import lombok.RequiredArgsConstructor;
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
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.MemberLoadCountsBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.MemberPageResultBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.MemberResultBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.MemberTaskCountBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.OptionRowBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.OverviewQueryBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.SummaryResultBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.TrendPointResultBO;
import online.longlian.app.pojo.bo.orgadmin.overview.OrgOverviewBOs.UserFixedCountRowBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.TaskInstanceLatestRejectionBO;
import online.longlian.app.service.user.UserSummaryResolver;
import online.longlian.app.usecase.overview.OrgOverviewFlowAnalyzer.FlowSnapshot;
import online.longlian.app.usecase.overview.OrgOverviewFlowAnalyzer.MemberLiveStats;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * 组织协作概况聚合用例：跨企划、项目、任务流与组织成员聚合整体进展、环节情况与成员实时在手状态。
 */
@Service
@RequiredArgsConstructor
public class OrgOverviewUseCase {

    private static final int TASK_BREAKDOWN_LIMIT = 3;

    private final OrgOverviewMapper orgOverviewMapper;
    private final TaskInstanceMapper taskInstanceMapper;
    private final UserSummaryResolver userSummaryResolver;
    private final Clock clock;

    public SummaryResultBO getSummary(OverviewQueryBO query) {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        OrgOverviewTimeRange range = OrgOverviewTimeRange.resolve(query.startDate(), query.endDate(), today);

        List<ItemPeriodRowBO> items = safeList(orgOverviewMapper.selectItemsInPeriod(
                query.orgId(), query.typeId(), range.startDateTime(), range.endExclusive()));
        List<CompletedTaskRowBO> completedTasks = safeList(orgOverviewMapper.selectCompletedTasksInPeriod(
                query.orgId(), query.typeId(), range.startDateTime(), range.endExclusive()));
        List<EnabledMemberRowBO> enabledMembers = safeList(orgOverviewMapper.selectEnabledOrgMembers(query.orgId()));
        List<OptionRowBO> projectTypes = safeList(orgOverviewMapper.selectOrgProjectTypeOptions(query.orgId()));

        Set<Long> rejectedIds = loadRejectedInstanceIds(completedTasks);
        FlowSnapshot snapshot = loadActiveFlowSnapshot(query.orgId(), query.typeId(), now);

        int createdItemCount = 0;
        int completedItemCount = 0;
        double completedItemTotalDays = 0.0;
        for (ItemPeriodRowBO item : items) {
            if (range.isInRange(item.getCreatedAt())) {
                createdItemCount++;
            }
            if (Integer.valueOf(2).equals(item.getStatus()) && range.isInRange(item.getCompletedAt())) {
                completedItemCount++;
                if (item.getCreatedAt() != null && !item.getCreatedAt().isAfter(item.getCompletedAt())) {
                    completedItemTotalDays += Duration.between(item.getCreatedAt(), item.getCompletedAt()).toMinutes()
                            / (24.0 * 60.0);
                }
            }
        }
        Double avgItemCompletionDays = completedItemCount == 0
                ? null
                : OrgOverviewFlowAnalyzer.roundOneDecimal(completedItemTotalDays / completedItemCount);

        int touchedProjectCount = (int) completedTasks.stream()
                .map(CompletedTaskRowBO::getProjectId)
                .filter(Objects::nonNull)
                .distinct()
                .count();
        Integer firstPassRate = OrgOverviewFlowAnalyzer.computeFirstPassRate(completedTasks, rejectedIds);

        Set<Long> enabledUserIds = enabledMembers.stream()
                .map(EnabledMemberRowBO::getUserId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        int activeMemberCount = (int) completedTasks.stream()
                .map(CompletedTaskRowBO::getAssigneeId)
                .filter(enabledUserIds::contains)
                .distinct()
                .count();

        List<TrendPointResultBO> trend = range.buildTrend(completedTasks, items, today);

        return new SummaryResultBO(
                range.startDate(),
                range.endDate(),
                range.days(),
                completedItemCount,
                createdItemCount,
                avgItemCompletionDays,
                completedTasks.size(),
                touchedProjectCount,
                firstPassRate,
                snapshot.totalUnclaimed(),
                snapshot.totalStaleOver7Days(),
                activeMemberCount,
                enabledMembers.size(),
                trend,
                projectTypes);
    }

    public List<BaseTaskResultBO> listBaseTasks(OverviewQueryBO query) {
        LocalDateTime now = LocalDateTime.now(clock);
        OrgOverviewTimeRange range = OrgOverviewTimeRange.resolve(
                query.startDate(), query.endDate(), now.toLocalDate());

        List<BaseTaskOptionRowBO> baseTasks = safeList(orgOverviewMapper.selectEnabledBaseTasks(query.orgId()));
        if (baseTasks.isEmpty()) {
            return List.of();
        }

        List<CompletedTaskRowBO> completedTasks = safeList(orgOverviewMapper.selectCompletedTasksInPeriod(
                query.orgId(), query.typeId(), range.startDateTime(), range.endExclusive()));
        Set<Long> rejectedIds = loadRejectedInstanceIds(completedTasks);
        Map<Long, TreeMap<Integer, LocalDateTime>> stageCompletedByItem = loadStageCompletedTimes(completedTasks);
        FlowSnapshot snapshot = loadActiveFlowSnapshot(query.orgId(), query.typeId(), now);

        Map<Long, List<CompletedTaskRowBO>> completedByBaseTask = completedTasks.stream()
                .filter(row -> row.getBaseTaskId() != null)
                .collect(Collectors.groupingBy(CompletedTaskRowBO::getBaseTaskId));

        List<BaseTaskResultBO> result = new ArrayList<>(baseTasks.size());
        for (BaseTaskOptionRowBO bt : baseTasks) {
            List<CompletedTaskRowBO> btCompleted = completedByBaseTask.getOrDefault(bt.getId(), List.of());
            int unclaimed = snapshot.unclaimedByBaseTask().getOrDefault(bt.getId(), 0);
            int inProgress = snapshot.inProgressByBaseTask().getOrDefault(bt.getId(), 0);
            int holdingMembers = snapshot.holdingUsersByBaseTask().getOrDefault(bt.getId(), Set.of()).size();
            int activeMembers = (int) btCompleted.stream()
                    .map(CompletedTaskRowBO::getAssigneeId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .count();
            Double medianDays = OrgOverviewFlowAnalyzer.computeMedianDurationDays(btCompleted, stageCompletedByItem);
            Integer firstPassRate = OrgOverviewFlowAnalyzer.computeFirstPassRate(btCompleted, rejectedIds);
            boolean singleContributor = activeMembers == 1;

            result.add(new BaseTaskResultBO(
                    bt.getId(),
                    bt.getName(),
                    bt.getIcon(),
                    unclaimed,
                    inProgress,
                    activeMembers,
                    holdingMembers,
                    btCompleted.size(),
                    medianDays,
                    firstPassRate,
                    singleContributor));
        }
        return result;
    }

    public MemberPageResultBO listMembers(MemberListQueryBO query) {
        LocalDateTime now = LocalDateTime.now(clock);
        OrgOverviewTimeRange range = OrgOverviewTimeRange.resolve(
                query.startDate(), query.endDate(), now.toLocalDate());

        List<EnabledMemberRowBO> enabledMembers = safeList(orgOverviewMapper.selectEnabledOrgMembers(query.orgId()));
        if (enabledMembers.isEmpty()) {
            return new MemberPageResultBO(new MemberLoadCountsBO(0, 0, 0, 0), 0L, List.of());
        }

        List<CompletedTaskRowBO> completedTasks = safeList(orgOverviewMapper.selectCompletedTasksInPeriod(
                query.orgId(), query.typeId(), range.startDateTime(), range.endExclusive()));
        FlowSnapshot snapshot = loadActiveFlowSnapshot(query.orgId(), query.typeId(), now);
        Map<Long, Integer> fixedCounts = safeList(orgOverviewMapper.selectFixedAssignmentCountsByUser(
                        query.orgId(), query.typeId())).stream()
                .filter(row -> row.getUserId() != null)
                .collect(Collectors.toMap(UserFixedCountRowBO::getUserId, UserFixedCountRowBO::getCount, Integer::sum));

        Map<Long, List<CompletedTaskRowBO>> completedByUser = completedTasks.stream()
                .filter(row -> row.getAssigneeId() != null)
                .collect(Collectors.groupingBy(CompletedTaskRowBO::getAssigneeId));

        List<Long> userIds = enabledMembers.stream()
                .map(EnabledMemberRowBO::getUserId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, UserSummaryBO> userSummaries = userSummaryResolver.resolveByIds(userIds);

        List<MemberCandidate> allCandidates = new ArrayList<>(enabledMembers.size());
        int submittableMembers = 0;
        int waitingOnlyMembers = 0;
        int idleMembers = 0;

        for (EnabledMemberRowBO member : enabledMembers) {
            Long userId = member.getUserId();
            UserSummaryBO user = userSummaries.get(userId);
            if (user == null) {
                continue;
            }
            MemberLiveStats live = snapshot.memberLiveByUser()
                    .getOrDefault(userId, OrgOverviewFlowAnalyzer.EMPTY_MEMBER_LIVE);
            OrgOverviewMemberLoadState loadState = classifyLoadState(live);
            switch (loadState) {
                case SUBMITTABLE -> submittableMembers++;
                case WAITING_ONLY -> waitingOnlyMembers++;
                case IDLE -> idleMembers++;
                case ALL -> {
                    // never produced by classifyLoadState
                }
            }

            List<CompletedTaskRowBO> userCompleted = completedByUser.getOrDefault(userId, List.of());
            Set<Long> touchedBaseTaskIds = new HashSet<>(live.activeBaseTaskIds());
            for (CompletedTaskRowBO task : userCompleted) {
                if (task.getBaseTaskId() != null) {
                    touchedBaseTaskIds.add(task.getBaseTaskId());
                }
            }

            List<MemberTaskCountBO> breakdown = buildTaskBreakdown(userCompleted);
            String nickname = StringUtils.hasText(user.nickname()) ? user.nickname() : user.username();
            MemberResultBO result = new MemberResultBO(
                    member.getMemberId(),
                    userId,
                    nickname,
                    user.username(),
                    user.avatarUrl(),
                    live.submittableCount(),
                    live.waitingCount(),
                    live.submittableCount() + live.waitingCount(),
                    live.maxStaleDays(),
                    fixedCounts.getOrDefault(userId, 0),
                    userCompleted.size(),
                    breakdown,
                    member.getLastSubmittedAt());
            allCandidates.add(new MemberCandidate(result, loadState, touchedBaseTaskIds));
        }

        MemberLoadCountsBO counts = new MemberLoadCountsBO(
                allCandidates.size(), submittableMembers, waitingOnlyMembers, idleMembers);

        OrgOverviewMemberLoadState filterState = query.loadState() == null
                ? OrgOverviewMemberLoadState.ALL
                : query.loadState();
        String normalizedKeyword = StringUtils.hasText(query.keyword())
                ? query.keyword().trim().toLowerCase(Locale.ROOT)
                : null;

        List<MemberResultBO> filtered = allCandidates.stream()
                .filter(c -> filterState == OrgOverviewMemberLoadState.ALL || c.loadState() == filterState)
                .filter(c -> query.baseTaskId() == null || c.touchedBaseTaskIds().contains(query.baseTaskId()))
                .filter(c -> matchesKeyword(c.result(), normalizedKeyword))
                .map(MemberCandidate::result)
                .sorted(memberComparator(query.sortBy()))
                .toList();

        return new MemberPageResultBO(counts, filtered.size(), slicePage(filtered, query.page()));
    }

    private FlowSnapshot loadActiveFlowSnapshot(Long orgId, Long typeId, LocalDateTime now) {
        List<ActiveFlowNodeRowBO> rows = safeList(orgOverviewMapper.selectActiveFlowNodes(orgId, typeId));
        if (rows.isEmpty()) {
            return OrgOverviewFlowAnalyzer.EMPTY_SNAPSHOT;
        }
        List<Long> claimedIds = rows.stream()
                .filter(row -> Integer.valueOf(2).equals(row.getStatus()))
                .map(ActiveFlowNodeRowBO::getInstanceId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, LocalDateTime> latestRejectedAt = claimedIds.isEmpty()
                ? Collections.emptyMap()
                : safeList(taskInstanceMapper.selectLatestRejectedAtByInstanceIds(claimedIds)).stream()
                        .filter(row -> row.getTaskInstanceId() != null && row.getLatestRejectedAt() != null)
                        .collect(Collectors.toMap(
                                TaskInstanceLatestRejectionBO::getTaskInstanceId,
                                TaskInstanceLatestRejectionBO::getLatestRejectedAt,
                                (a, b) -> a.isAfter(b) ? a : b));
        return OrgOverviewFlowAnalyzer.analyzeActiveFlows(rows, latestRejectedAt, now);
    }

    private Set<Long> loadRejectedInstanceIds(List<CompletedTaskRowBO> completedTasks) {
        List<Long> ids = completedTasks.stream()
                .map(CompletedTaskRowBO::getInstanceId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(safeList(orgOverviewMapper.selectRejectedInstanceIds(ids)));
    }

    private Map<Long, TreeMap<Integer, LocalDateTime>> loadStageCompletedTimes(
            List<CompletedTaskRowBO> completedTasks) {
        List<Long> itemIds = completedTasks.stream()
                .map(CompletedTaskRowBO::getItemId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (itemIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return OrgOverviewFlowAnalyzer.indexStageCompletedTimes(
                safeList(orgOverviewMapper.selectItemStageCompletedTimes(itemIds)));
    }

    private static OrgOverviewMemberLoadState classifyLoadState(MemberLiveStats live) {
        if (live.submittableCount() > 0) {
            return OrgOverviewMemberLoadState.SUBMITTABLE;
        }
        if (live.waitingCount() > 0) {
            return OrgOverviewMemberLoadState.WAITING_ONLY;
        }
        return OrgOverviewMemberLoadState.IDLE;
    }

    private static List<MemberTaskCountBO> buildTaskBreakdown(List<CompletedTaskRowBO> tasks) {
        if (tasks.isEmpty()) {
            return List.of();
        }
        Map<Long, String> namesById = new HashMap<>();
        Map<Long, Integer> countsById = new HashMap<>();
        for (CompletedTaskRowBO task : tasks) {
            if (task.getBaseTaskId() == null) {
                continue;
            }
            namesById.putIfAbsent(task.getBaseTaskId(), task.getBaseTaskName());
            countsById.merge(task.getBaseTaskId(), 1, Integer::sum);
        }
        return countsById.entrySet().stream()
                .sorted(Map.Entry.<Long, Integer>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(Map.Entry.comparingByKey()))
                .limit(TASK_BREAKDOWN_LIMIT)
                .map(entry -> new MemberTaskCountBO(
                        entry.getKey(),
                        namesById.getOrDefault(entry.getKey(), ""),
                        entry.getValue()))
                .toList();
    }

    private static boolean matchesKeyword(MemberResultBO member, String normalizedKeyword) {
        if (normalizedKeyword == null) {
            return true;
        }
        if (member.nickname() != null && member.nickname().toLowerCase(Locale.ROOT).contains(normalizedKeyword)) {
            return true;
        }
        return member.username() != null && member.username().toLowerCase(Locale.ROOT).contains(normalizedKeyword);
    }

    private static Comparator<MemberResultBO> memberComparator(OrgOverviewMemberSortBy sortBy) {
        OrgOverviewMemberSortBy effective = sortBy == null ? OrgOverviewMemberSortBy.SUBMITTABLE_DESC : sortBy;
        Comparator<MemberResultBO> byStaleDesc = Comparator.comparing(
                MemberResultBO::maxStaleDays, Comparator.nullsLast(Comparator.reverseOrder()));
        Comparator<MemberResultBO> bySubmittableDesc = Comparator.comparingInt(MemberResultBO::submittableCount)
                .reversed();
        Comparator<MemberResultBO> byWaitingDesc = Comparator.comparingInt(MemberResultBO::waitingCount)
                .reversed();
        Comparator<MemberResultBO> byCompletedDesc = Comparator.comparingInt(MemberResultBO::periodCompletedCount)
                .reversed();
        Comparator<MemberResultBO> byRecentDesc = Comparator.comparing(
                MemberResultBO::lastSubmittedAt, Comparator.nullsLast(Comparator.reverseOrder()));
        Comparator<MemberResultBO> tieBreaker = Comparator.comparing(MemberResultBO::memberId);

        return switch (effective) {
            case SUBMITTABLE_DESC -> bySubmittableDesc.thenComparing(byStaleDesc)
                    .thenComparing(byWaitingDesc).thenComparing(tieBreaker);
            case STALE_DESC -> byStaleDesc.thenComparing(bySubmittableDesc)
                    .thenComparing(byWaitingDesc).thenComparing(tieBreaker);
            case COMPLETED_DESC -> byCompletedDesc.thenComparing(bySubmittableDesc)
                    .thenComparing(byWaitingDesc).thenComparing(tieBreaker);
            case RECENT_DESC -> byRecentDesc.thenComparing(bySubmittableDesc)
                    .thenComparing(byWaitingDesc).thenComparing(tieBreaker);
        };
    }

    private static List<MemberResultBO> slicePage(List<MemberResultBO> list, PageParamsBO page) {
        if (list.isEmpty()) {
            return List.of();
        }
        long pageNum = page == null || page.getPageNum() == null || page.getPageNum() < 1 ? 1L : page.getPageNum();
        long pageSize = page == null || page.getPageSize() == null || page.getPageSize() < 1 ? 20L : page.getPageSize();
        int fromIndex = (int) Math.min((pageNum - 1L) * pageSize, list.size());
        int toIndex = (int) Math.min(fromIndex + pageSize, list.size());
        return list.subList(fromIndex, toIndex);
    }

    private static <T> List<T> safeList(List<T> list) {
        return list == null ? List.of() : list;
    }

    private record MemberCandidate(
            MemberResultBO result,
            OrgOverviewMemberLoadState loadState,
            Set<Long> touchedBaseTaskIds
    ) {
    }
}
