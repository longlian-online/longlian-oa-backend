package online.longlian.app.usecase.workshop;

import online.longlian.app.common.enumeration.WorkshopBlockerSortBy;
import online.longlian.app.common.enumeration.WorkshopBlockerType;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.bo.common.UserSummaryBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerItemResultBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerListParamsBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerNodeRowBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerPageResultBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerProjectResultBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerSlotResultBO;
import online.longlian.app.pojo.bo.project.workshop.blocker.WorkshopBlockerSummaryBO;
import online.longlian.app.pojo.bo.workflow.task.ItemStageNodeStatusBO;
import online.longlian.app.service.workflow.task.stage.SlotLabels;
import online.longlian.common.enumeration.TaskInstanceStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;

@Component
class WorkshopBlockerAssembler {

    public WorkshopBlockerPageResultBO assemble(
            List<WorkshopBlockerNodeRowBO> rows,
            Map<Long, LocalDateTime> latestRejectedAtByInstance,
            Map<Long, UserSummaryBO> userSummaries,
            Map<Long, String> thumbnailUrlByProjectId,
            WorkshopBlockerListParamsBO params,
            boolean canViewOrg,
            LocalDateTime now) {
        if (rows == null || rows.isEmpty()) {
            return new WorkshopBlockerPageResultBO(
                    canViewOrg, new WorkshopBlockerSummaryBO(0, 0, 0, 0), 0L, List.of());
        }

        FilterCriteria criteria = toFilterCriteria(params);
        SummaryCounter counter = new SummaryCounter();
        Map<Long, List<WorkshopBlockerNodeRowBO>> rowsByProject = rows.stream()
                .collect(Collectors.groupingBy(WorkshopBlockerNodeRowBO::getProjectId,
                        LinkedHashMap::new, Collectors.toList()));

        List<WorkshopBlockerProjectResultBO> matchedProjects = new ArrayList<>();
        for (List<WorkshopBlockerNodeRowBO> projectRows : rowsByProject.values()) {
            WorkshopBlockerProjectResultBO project = assembleProject(
                    projectRows, latestRejectedAtByInstance, userSummaries,
                    thumbnailUrlByProjectId, params.getUserId(), criteria, counter, now);
            if (project != null) {
                matchedProjects.add(project);
            }
        }

        matchedProjects.sort(projectComparator(criteria.sortBy()));
        return new WorkshopBlockerPageResultBO(
                canViewOrg,
                counter.toSummary(),
                matchedProjects.size(),
                slicePage(matchedProjects, params.getPage()));
    }

    private WorkshopBlockerProjectResultBO assembleProject(
            List<WorkshopBlockerNodeRowBO> projectRows,
            Map<Long, LocalDateTime> latestRejectedAtByInstance,
            Map<Long, UserSummaryBO> userSummaries,
            Map<Long, String> thumbnailUrlByProjectId,
            Long currentUserId,
            FilterCriteria criteria,
            SummaryCounter counter,
            LocalDateTime now) {
        WorkshopBlockerNodeRowBO sample = projectRows.get(0);
        UserSummaryBO leader = sample.getLeaderId() != null ? userSummaries.get(sample.getLeaderId()) : null;
        String leaderNickname = resolveDisplayName(leader);
        String leaderAvatarUrl = leader != null ? leader.avatarUrl() : null;

        Map<Long, List<WorkshopBlockerNodeRowBO>> rowsByItem = projectRows.stream()
                .collect(Collectors.groupingBy(WorkshopBlockerNodeRowBO::getItemId,
                        LinkedHashMap::new, Collectors.toList()));

        List<WorkshopBlockerItemResultBO> matchedItems = new ArrayList<>();
        for (List<WorkshopBlockerNodeRowBO> itemRows : rowsByItem.values()) {
            WorkshopBlockerItemResultBO item = assembleItem(
                    sample.getProjectTitle(), leaderNickname, itemRows,
                    latestRejectedAtByInstance, userSummaries, criteria, counter, now);
            if (item != null) {
                matchedItems.add(item);
            }
        }
        if (matchedItems.isEmpty()) {
            return null;
        }

        matchedItems.sort(itemComparator(criteria.sortBy()));
        long projectMaxHours = matchedItems.stream()
                .mapToLong(WorkshopBlockerItemResultBO::maxStaleHours)
                .max()
                .orElse(0L);
        return new WorkshopBlockerProjectResultBO(
                sample.getProjectId(),
                sample.getProjectTitle(),
                sample.getTypeName(),
                thumbnailUrlByProjectId.get(sample.getProjectId()),
                sample.getLeaderId(),
                leaderNickname,
                leaderAvatarUrl,
                Objects.equals(sample.getLeaderId(), currentUserId),
                projectMaxHours,
                (int) (projectMaxHours / 24L),
                matchedItems);
    }

    private WorkshopBlockerItemResultBO assembleItem(
            String projectTitle,
            String leaderNickname,
            List<WorkshopBlockerNodeRowBO> itemRows,
            Map<Long, LocalDateTime> latestRejectedAtByInstance,
            Map<Long, UserSummaryBO> userSummaries,
            FilterCriteria criteria,
            SummaryCounter counter,
            LocalDateTime now) {
        ItemBlockerCandidate candidate = evaluateItem(itemRows, latestRejectedAtByInstance, userSummaries, now);
        List<WorkshopBlockerSlotResultBO> baseSlots = candidate.slots().stream()
                .filter(slot -> slot.staleHours() >= criteria.minStaleHours())
                .filter(slot -> !criteria.onlyRejected() || slot.wasRejected())
                .toList();
        if (baseSlots.isEmpty()) {
            return null;
        }
        if (criteria.keyword() != null && !matchesKeyword(
                criteria.keyword(), projectTitle, leaderNickname, candidate.itemTitle(), baseSlots)) {
            return null;
        }

        counter.record(baseSlots);

        List<WorkshopBlockerSlotResultBO> finalSlots = baseSlots.stream()
                .filter(s -> criteria.filterType() == WorkshopBlockerType.ALL || s.kind() == criteria.filterType())
                .filter(s -> criteria.assigneeId() == null || Objects.equals(s.assigneeId(), criteria.assigneeId()))
                .toList();
        if (finalSlots.isEmpty()) {
            return null;
        }

        List<WorkshopBlockerSlotResultBO> sortedSlots = sortSlots(finalSlots, criteria.sortBy());
        long itemMaxHours = sortedSlots.stream()
                .mapToLong(WorkshopBlockerSlotResultBO::staleHours)
                .max()
                .orElse(0L);
        return new WorkshopBlockerItemResultBO(
                candidate.itemId(),
                candidate.itemTitle(),
                candidate.stageIndex(),
                candidate.stageTotal(),
                candidate.stageCompletedCount(),
                candidate.stageNodeCount(),
                candidate.allCompleted(),
                itemMaxHours,
                (int) (itemMaxHours / 24L),
                sortedSlots);
    }

    private ItemBlockerCandidate evaluateItem(
            List<WorkshopBlockerNodeRowBO> itemRows,
            Map<Long, LocalDateTime> latestRejectedAtByInstance,
            Map<Long, UserSummaryBO> userSummaries,
            LocalDateTime now) {
        WorkshopBlockerNodeRowBO first = itemRows.get(0);
        TreeMap<Integer, List<WorkshopBlockerNodeRowBO>> stages = itemRows.stream()
                .collect(Collectors.groupingBy(
                        row -> row.getSort() == null ? 0 : row.getSort(),
                        TreeMap::new,
                        Collectors.toList()));
        List<Integer> stageSorts = new ArrayList<>(stages.keySet());
        int stageTotal = stageSorts.size();
        Integer currentSort = findFirstIncompleteStage(stages);

        if (currentSort == null) {
            return buildReadyToCompleteCandidate(first, itemRows, stageTotal, now);
        }

        int currentStageIndex = stageSorts.indexOf(currentSort) + 1;
        List<WorkshopBlockerNodeRowBO> currentStageRows = stages.get(currentSort);
        LocalDateTime stageUnlockedAt = resolveStageUnlockedAt(currentStageIndex, stageSorts, stages, now);
        List<ItemStageNodeStatusBO> itemNodes = toStageNodeStatuses(itemRows);
        int completedCount = (int) currentStageRows.stream()
                .filter(row -> row.getStatus() == TaskInstanceStatus.COMPLETED)
                .count();

        List<WorkshopBlockerSlotResultBO> slots = currentStageRows.stream()
                .filter(row -> row.getStatus() != TaskInstanceStatus.COMPLETED)
                .map(row -> buildActiveSlot(
                        row, itemNodes, stageUnlockedAt, latestRejectedAtByInstance, userSummaries, now))
                .toList();

        return new ItemBlockerCandidate(
                first.getItemId(),
                first.getItemTitle(),
                currentStageIndex,
                stageTotal,
                completedCount,
                currentStageRows.size(),
                false,
                slots);
    }

    private static Integer findFirstIncompleteStage(TreeMap<Integer, List<WorkshopBlockerNodeRowBO>> stages) {
        for (Map.Entry<Integer, List<WorkshopBlockerNodeRowBO>> entry : stages.entrySet()) {
            if (entry.getValue().stream().anyMatch(row -> row.getStatus() != TaskInstanceStatus.COMPLETED)) {
                return entry.getKey();
            }
        }
        return null;
    }

    private static ItemBlockerCandidate buildReadyToCompleteCandidate(
            WorkshopBlockerNodeRowBO first,
            List<WorkshopBlockerNodeRowBO> itemRows,
            int stageTotal,
            LocalDateTime now) {
        LocalDateTime lastCompletedAt = itemRows.stream()
                .map(row -> firstNonNull(row.getCompletedAt(), row.getUpdatedAt(), row.getCreatedAt()))
                .filter(Objects::nonNull)
                .max(LocalDateTime::compareTo)
                .orElse(now);
        long staleHours = computeStaleHours(lastCompletedAt, now);
        WorkshopBlockerSlotResultBO readySlot = new WorkshopBlockerSlotResultBO(
                null,
                WorkshopBlockerType.READY_TO_COMPLETE,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                lastCompletedAt,
                staleHours,
                (int) (staleHours / 24L),
                false,
                null);
        return new ItemBlockerCandidate(
                first.getItemId(),
                first.getItemTitle(),
                stageTotal,
                stageTotal,
                itemRows.size(),
                itemRows.size(),
                true,
                List.of(readySlot));
    }

    private static List<ItemStageNodeStatusBO> toStageNodeStatuses(List<WorkshopBlockerNodeRowBO> itemRows) {
        return itemRows.stream()
                .map(row -> new ItemStageNodeStatusBO(
                        row.getItemId(),
                        row.getNodeId(),
                        row.getNodeName(),
                        row.getSort(),
                        row.getParallelSort(),
                        row.getStatus() == TaskInstanceStatus.COMPLETED))
                .toList();
    }

    private static WorkshopBlockerSlotResultBO buildActiveSlot(
            WorkshopBlockerNodeRowBO row,
            List<ItemStageNodeStatusBO> itemNodes,
            LocalDateTime stageUnlockedAt,
            Map<Long, LocalDateTime> latestRejectedAtByInstance,
            Map<Long, UserSummaryBO> userSummaries,
            LocalDateTime now) {
        SlotLabels.Position position = SlotLabels.of(row.getNodeId(), itemNodes);
        LocalDateTime lastRejectedAt = latestRejectedAtByInstance.get(row.getInstanceId());
        boolean wasRejected = lastRejectedAt != null;

        if (row.getStatus() == TaskInstanceStatus.CLAIMED) {
            LocalDateTime blockedSince = maxTime(stageUnlockedAt, row.getClaimedAt(), lastRejectedAt);
            long staleHours = computeStaleHours(blockedSince, now);
            UserSummaryBO assignee = row.getAssigneeId() != null ? userSummaries.get(row.getAssigneeId()) : null;
            return new WorkshopBlockerSlotResultBO(
                    row.getInstanceId(),
                    WorkshopBlockerType.CLAIMED_STALE,
                    row.getNodeName(),
                    position.slotIndex(),
                    position.slotTotal(),
                    position.serialStep(),
                    row.getAssigneeId(),
                    resolveDisplayName(assignee),
                    assignee != null ? assignee.avatarUrl() : null,
                    blockedSince,
                    staleHours,
                    (int) (staleHours / 24L),
                    wasRejected,
                    row.getDraftUpdatedAt());
        }

        LocalDateTime blockedSince = maxTime(stageUnlockedAt, row.getUpdatedAt(), row.getCreatedAt());
        long staleHours = computeStaleHours(blockedSince, now);
        return new WorkshopBlockerSlotResultBO(
                row.getInstanceId(),
                WorkshopBlockerType.UNCLAIMED,
                row.getNodeName(),
                position.slotIndex(),
                position.slotTotal(),
                position.serialStep(),
                null,
                null,
                null,
                blockedSince,
                staleHours,
                (int) (staleHours / 24L),
                wasRejected,
                null);
    }

    private static LocalDateTime resolveStageUnlockedAt(
            int currentStageIndex,
            List<Integer> stageSorts,
            Map<Integer, List<WorkshopBlockerNodeRowBO>> stages,
            LocalDateTime fallback) {
        if (currentStageIndex <= 1) {
            return stages.get(stageSorts.get(0)).stream()
                    .map(WorkshopBlockerNodeRowBO::getCreatedAt)
                    .filter(Objects::nonNull)
                    .min(LocalDateTime::compareTo)
                    .orElse(fallback);
        }
        return stages.get(stageSorts.get(currentStageIndex - 2)).stream()
                .map(row -> firstNonNull(row.getCompletedAt(), row.getUpdatedAt(), row.getCreatedAt()))
                .filter(Objects::nonNull)
                .max(LocalDateTime::compareTo)
                .orElse(fallback);
    }

    private static long computeStaleHours(LocalDateTime since, LocalDateTime now) {
        if (since == null || since.isAfter(now)) {
            return 0L;
        }
        return Duration.between(since, now).toHours();
    }

    private static LocalDateTime maxTime(LocalDateTime... candidates) {
        LocalDateTime best = null;
        for (LocalDateTime candidate : candidates) {
            if (candidate != null && (best == null || candidate.isAfter(best))) {
                best = candidate;
            }
        }
        return best;
    }

    private static LocalDateTime firstNonNull(LocalDateTime... candidates) {
        for (LocalDateTime candidate : candidates) {
            if (candidate != null) {
                return candidate;
            }
        }
        return null;
    }

    private static boolean matchesKeyword(
            String keyword,
            String projectTitle,
            String leaderNickname,
            String itemTitle,
            List<WorkshopBlockerSlotResultBO> slots) {
        if (containsIgnoreCase(projectTitle, keyword)
                || containsIgnoreCase(leaderNickname, keyword)
                || containsIgnoreCase(itemTitle, keyword)) {
            return true;
        }
        return slots.stream().anyMatch(slot ->
                containsIgnoreCase(slot.nodeName(), keyword)
                        || containsIgnoreCase(slot.assigneeNickname(), keyword));
    }

    private static boolean containsIgnoreCase(String text, String keyword) {
        return text != null && text.toLowerCase(Locale.ROOT).contains(keyword);
    }

    private static String resolveDisplayName(UserSummaryBO user) {
        if (user == null) {
            return null;
        }
        return StringUtils.hasText(user.nickname()) ? user.nickname() : user.username();
    }

    private static List<WorkshopBlockerSlotResultBO> sortSlots(
            List<WorkshopBlockerSlotResultBO> slots,
            WorkshopBlockerSortBy sortBy) {
        Comparator<WorkshopBlockerSlotResultBO> cmp = sortBy == WorkshopBlockerSortBy.STALE_ASC
                ? Comparator.comparingLong(WorkshopBlockerSlotResultBO::staleHours)
                : Comparator.comparingLong(WorkshopBlockerSlotResultBO::staleHours).reversed();
        cmp = cmp.thenComparing(WorkshopBlockerSlotResultBO::instanceId, Comparator.nullsLast(Long::compareTo));
        return slots.stream().sorted(cmp).toList();
    }

    private static Comparator<WorkshopBlockerItemResultBO> itemComparator(WorkshopBlockerSortBy sortBy) {
        Comparator<WorkshopBlockerItemResultBO> cmp = sortBy == WorkshopBlockerSortBy.STALE_ASC
                ? Comparator.comparingLong(WorkshopBlockerItemResultBO::maxStaleHours)
                : Comparator.comparingLong(WorkshopBlockerItemResultBO::maxStaleHours).reversed();
        return cmp.thenComparing(WorkshopBlockerItemResultBO::itemId, Comparator.nullsLast(Long::compareTo));
    }

    private static Comparator<WorkshopBlockerProjectResultBO> projectComparator(WorkshopBlockerSortBy sortBy) {
        Comparator<WorkshopBlockerProjectResultBO> cmp = sortBy == WorkshopBlockerSortBy.STALE_ASC
                ? Comparator.comparingLong(WorkshopBlockerProjectResultBO::maxStaleHours)
                : Comparator.comparingLong(WorkshopBlockerProjectResultBO::maxStaleHours).reversed();
        return cmp.thenComparing(WorkshopBlockerProjectResultBO::projectId, Comparator.nullsLast(Long::compareTo));
    }

    private static List<WorkshopBlockerProjectResultBO> slicePage(
            List<WorkshopBlockerProjectResultBO> projects,
            PageParamsBO page) {
        int offset = Math.max(0, (page.getPageNum() - 1) * page.getPageSize());
        if (offset >= projects.size()) {
            return Collections.emptyList();
        }
        int end = Math.min(projects.size(), offset + page.getPageSize());
        return List.copyOf(projects.subList(offset, end));
    }

    private static FilterCriteria toFilterCriteria(WorkshopBlockerListParamsBO params) {
        int minDays = Math.max(0, Objects.requireNonNullElse(params.getMinStaleDays(), 0));
        String keyword = StringUtils.hasText(params.getKeyword())
                ? params.getKeyword().trim().toLowerCase(Locale.ROOT)
                : null;
        WorkshopBlockerType filterType = Objects.requireNonNullElse(params.getBlockerType(), WorkshopBlockerType.ALL);
        WorkshopBlockerSortBy sortBy = Objects.requireNonNullElse(params.getSortBy(), WorkshopBlockerSortBy.STALE_DESC);
        return new FilterCriteria(minDays * 24L, Boolean.TRUE.equals(params.getOnlyRejected()),
                keyword, params.getAssigneeId(), filterType, sortBy);
    }

    private record FilterCriteria(
            long minStaleHours,
            boolean onlyRejected,
            String keyword,
            Long assigneeId,
            WorkshopBlockerType filterType,
            WorkshopBlockerSortBy sortBy
    ) {
    }

    private static final class SummaryCounter {
        private int all;
        private int unclaimed;
        private int claimedStale;
        private int readyToComplete;

        void record(List<WorkshopBlockerSlotResultBO> baseSlots) {
            all++;
            if (baseSlots.stream().anyMatch(s -> s.kind() == WorkshopBlockerType.UNCLAIMED)) {
                unclaimed++;
            }
            if (baseSlots.stream().anyMatch(s -> s.kind() == WorkshopBlockerType.CLAIMED_STALE)) {
                claimedStale++;
            }
            if (baseSlots.stream().anyMatch(s -> s.kind() == WorkshopBlockerType.READY_TO_COMPLETE)) {
                readyToComplete++;
            }
        }

        WorkshopBlockerSummaryBO toSummary() {
            return new WorkshopBlockerSummaryBO(all, unclaimed, claimedStale, readyToComplete);
        }
    }

    private record ItemBlockerCandidate(
            Long itemId,
            String itemTitle,
            int stageIndex,
            int stageTotal,
            int stageCompletedCount,
            int stageNodeCount,
            boolean allCompleted,
            List<WorkshopBlockerSlotResultBO> slots
    ) {
    }
}
