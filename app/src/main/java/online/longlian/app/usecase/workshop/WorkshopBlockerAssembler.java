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
            return new WorkshopBlockerPageResultBO(canViewOrg, WorkshopBlockerSummaryBO.empty(), 0L, List.of());
        }

        Map<Long, List<WorkshopBlockerNodeRowBO>> rowsByProject = rows.stream()
                .collect(Collectors.groupingBy(WorkshopBlockerNodeRowBO::getProjectId,
                        LinkedHashMap::new, Collectors.toList()));

        int minStaleDays = params.getMinStaleDays() == null ? 0 : Math.max(0, params.getMinStaleDays());
        long minStaleHours = minStaleDays * 24L;
        boolean onlyRejected = Boolean.TRUE.equals(params.getOnlyRejected());
        String keyword = StringUtils.hasText(params.getKeyword())
                ? params.getKeyword().trim().toLowerCase(Locale.ROOT)
                : null;
        WorkshopBlockerType filterType = params.getBlockerType() == null
                ? WorkshopBlockerType.ALL
                : params.getBlockerType();
        WorkshopBlockerSortBy sortBy = params.getSortBy() == null
                ? WorkshopBlockerSortBy.STALE_DESC
                : params.getSortBy();

        int allItemCount = 0;
        int unclaimedItemCount = 0;
        int claimedStaleItemCount = 0;
        int readyToCompleteItemCount = 0;

        List<WorkshopBlockerProjectResultBO> matchedProjects = new ArrayList<>();

        for (List<WorkshopBlockerNodeRowBO> projectRows : rowsByProject.values()) {
            WorkshopBlockerNodeRowBO sample = projectRows.get(0);
            UserSummaryBO leader = sample.getLeaderId() != null ? userSummaries.get(sample.getLeaderId()) : null;
            String leaderNickname = resolveDisplayName(leader);
            String leaderAvatarUrl = leader != null ? leader.avatarUrl() : null;

            Map<Long, List<WorkshopBlockerNodeRowBO>> rowsByItem = projectRows.stream()
                    .collect(Collectors.groupingBy(WorkshopBlockerNodeRowBO::getItemId,
                            LinkedHashMap::new, Collectors.toList()));

            List<WorkshopBlockerItemResultBO> matchedItems = new ArrayList<>();
            for (List<WorkshopBlockerNodeRowBO> itemRows : rowsByItem.values()) {
                ItemBlockerCandidate candidate = evaluateItem(itemRows, latestRejectedAtByInstance, userSummaries, now);
                if (candidate == null) {
                    continue;
                }

                List<WorkshopBlockerSlotResultBO> baseSlots = candidate.slots().stream()
                        .filter(slot -> slot.staleHours() >= minStaleHours)
                        .filter(slot -> !onlyRejected || slot.wasRejected())
                        .toList();
                if (baseSlots.isEmpty()) {
                    continue;
                }
                if (keyword != null && !matchesKeyword(keyword, sample.getProjectTitle(), leaderNickname,
                        candidate.itemTitle(), baseSlots)) {
                    continue;
                }

                allItemCount++;
                if (baseSlots.stream().anyMatch(s -> s.kind() == WorkshopBlockerType.UNCLAIMED)) {
                    unclaimedItemCount++;
                }
                if (baseSlots.stream().anyMatch(s -> s.kind() == WorkshopBlockerType.CLAIMED_STALE)) {
                    claimedStaleItemCount++;
                }
                if (baseSlots.stream().anyMatch(s -> s.kind() == WorkshopBlockerType.READY_TO_COMPLETE)) {
                    readyToCompleteItemCount++;
                }

                List<WorkshopBlockerSlotResultBO> finalSlots = filterType == WorkshopBlockerType.ALL
                        ? baseSlots
                        : baseSlots.stream().filter(s -> s.kind() == filterType).toList();
                if (finalSlots.isEmpty()) {
                    continue;
                }

                List<WorkshopBlockerSlotResultBO> sortedSlots = sortSlots(finalSlots, sortBy);
                long itemMaxHours = sortedSlots.stream()
                        .mapToLong(WorkshopBlockerSlotResultBO::staleHours)
                        .max()
                        .orElse(0L);
                matchedItems.add(new WorkshopBlockerItemResultBO(
                        candidate.itemId(),
                        candidate.itemTitle(),
                        candidate.stageIndex(),
                        candidate.stageTotal(),
                        candidate.stageCompletedCount(),
                        candidate.stageNodeCount(),
                        candidate.allCompleted(),
                        itemMaxHours,
                        (int) (itemMaxHours / 24L),
                        sortedSlots));
            }

            if (matchedItems.isEmpty()) {
                continue;
            }

            matchedItems.sort(itemComparator(sortBy));
            long projectMaxHours = matchedItems.stream()
                    .mapToLong(WorkshopBlockerItemResultBO::maxStaleHours)
                    .max()
                    .orElse(0L);
            matchedProjects.add(new WorkshopBlockerProjectResultBO(
                    sample.getProjectId(),
                    sample.getProjectTitle(),
                    sample.getTypeName(),
                    thumbnailUrlByProjectId.get(sample.getProjectId()),
                    sample.getLeaderId(),
                    leaderNickname,
                    leaderAvatarUrl,
                    Objects.equals(sample.getLeaderId(), params.getUserId()),
                    projectMaxHours,
                    (int) (projectMaxHours / 24L),
                    matchedItems));
        }

        matchedProjects.sort(projectComparator(sortBy));

        WorkshopBlockerSummaryBO summary = new WorkshopBlockerSummaryBO(
                allItemCount, unclaimedItemCount, claimedStaleItemCount, readyToCompleteItemCount);
        long total = matchedProjects.size();
        List<WorkshopBlockerProjectResultBO> paged = slicePage(matchedProjects, params.getPage());
        return new WorkshopBlockerPageResultBO(canViewOrg, summary, total, paged);
    }

    private ItemBlockerCandidate evaluateItem(
            List<WorkshopBlockerNodeRowBO> itemRows,
            Map<Long, LocalDateTime> latestRejectedAtByInstance,
            Map<Long, UserSummaryBO> userSummaries,
            LocalDateTime now) {
        if (itemRows.isEmpty()) {
            return null;
        }
        WorkshopBlockerNodeRowBO first = itemRows.get(0);
        TreeMap<Integer, List<WorkshopBlockerNodeRowBO>> stages = itemRows.stream()
                .collect(Collectors.groupingBy(
                        row -> row.getSort() == null ? 0 : row.getSort(),
                        TreeMap::new,
                        Collectors.toList()));
        List<Integer> stageSorts = new ArrayList<>(stages.keySet());
        int stageTotal = stageSorts.size();

        Integer currentSort = null;
        for (Map.Entry<Integer, List<WorkshopBlockerNodeRowBO>> entry : stages.entrySet()) {
            boolean hasIncomplete = entry.getValue().stream()
                    .anyMatch(row -> row.getStatus() != TaskInstanceStatus.COMPLETED);
            if (hasIncomplete) {
                currentSort = entry.getKey();
                break;
            }
        }

        if (currentSort == null) {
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

        int currentStageIndex = stageSorts.indexOf(currentSort) + 1;
        List<WorkshopBlockerNodeRowBO> currentStageRows = stages.get(currentSort);
        LocalDateTime stageUnlockedAt = resolveStageUnlockedAt(currentStageIndex, stageSorts, stages, now);

        List<ItemStageNodeStatusBO> itemNodes = itemRows.stream()
                .map(row -> new ItemStageNodeStatusBO(
                        row.getItemId(),
                        row.getNodeId(),
                        row.getNodeName(),
                        row.getSort(),
                        row.getParallelSort(),
                        row.getStatus() == TaskInstanceStatus.COMPLETED))
                .toList();

        int completedCount = (int) currentStageRows.stream()
                .filter(row -> row.getStatus() == TaskInstanceStatus.COMPLETED)
                .count();

        List<WorkshopBlockerSlotResultBO> slots = new ArrayList<>();
        for (WorkshopBlockerNodeRowBO row : currentStageRows) {
            if (row.getStatus() == TaskInstanceStatus.COMPLETED) {
                continue;
            }
            SlotLabels.Position position = SlotLabels.of(row.getNodeId(), itemNodes);
            LocalDateTime lastRejectedAt = latestRejectedAtByInstance.get(row.getInstanceId());
            boolean wasRejected = lastRejectedAt != null;

            if (row.getStatus() == TaskInstanceStatus.CLAIMED) {
                LocalDateTime blockedSince = maxTime(stageUnlockedAt, row.getClaimedAt(), lastRejectedAt);
                if (blockedSince == null) {
                    blockedSince = firstNonNull(row.getUpdatedAt(), row.getCreatedAt(), now);
                }
                long staleHours = computeStaleHours(blockedSince, now);
                UserSummaryBO assignee = row.getAssigneeId() != null ? userSummaries.get(row.getAssigneeId()) : null;
                slots.add(new WorkshopBlockerSlotResultBO(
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
                        row.getDraftUpdatedAt()));
            } else {
                LocalDateTime blockedSince = maxTime(stageUnlockedAt, row.getUpdatedAt(), row.getCreatedAt());
                if (blockedSince == null) {
                    blockedSince = now;
                }
                long staleHours = computeStaleHours(blockedSince, now);
                slots.add(new WorkshopBlockerSlotResultBO(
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
                        null));
            }
        }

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

    private static LocalDateTime resolveStageUnlockedAt(
            int currentStageIndex,
            List<Integer> stageSorts,
            Map<Integer, List<WorkshopBlockerNodeRowBO>> stages,
            LocalDateTime fallback) {
        if (currentStageIndex <= 1) {
            List<WorkshopBlockerNodeRowBO> firstStage = stages.get(stageSorts.get(0));
            return firstStage.stream()
                    .map(WorkshopBlockerNodeRowBO::getCreatedAt)
                    .filter(Objects::nonNull)
                    .min(LocalDateTime::compareTo)
                    .orElse(fallback);
        }
        List<WorkshopBlockerNodeRowBO> prevStage = stages.get(stageSorts.get(currentStageIndex - 2));
        return prevStage.stream()
                .map(row -> firstNonNull(row.getCompletedAt(), row.getUpdatedAt(), row.getCreatedAt()))
                .filter(Objects::nonNull)
                .max(LocalDateTime::compareTo)
                .orElse(fallback);
    }

    private static long computeStaleHours(LocalDateTime since, LocalDateTime now) {
        if (since == null || now == null || since.isAfter(now)) {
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
        if (StringUtils.hasText(user.nickname())) {
            return user.nickname();
        }
        return user.username();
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
        if (projects.isEmpty()) {
            return Collections.emptyList();
        }
        int offset = Math.max(0, (page.getPageNum() - 1) * page.getPageSize());
        if (offset >= projects.size()) {
            return Collections.emptyList();
        }
        int end = Math.min(projects.size(), offset + page.getPageSize());
        return List.copyOf(projects.subList(offset, end));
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
