package online.longlian.app.usecase.workshop;

import online.longlian.app.common.enumeration.WorkshopBlockerScope;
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
import online.longlian.common.enumeration.TaskInstanceStatus;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class WorkshopBlockerAssemblerTest {

    private final WorkshopBlockerAssembler assembler = new WorkshopBlockerAssembler();
    private final LocalDateTime now = LocalDateTime.of(2026, 12, 6, 12, 0);

    @Test
    void shouldReturnEmptyWhenRowsEmpty() {
        WorkshopBlockerPageResultBO result = assembler.assemble(
                List.of(),
                Map.of(),
                Map.of(),
                Map.of(),
                defaultParams(),
                true,
                now);

        assertThat(result.canViewOrg()).isTrue();
        assertThat(result.total()).isZero();
        assertThat(result.list()).isEmpty();
        assertThat(result.summary().allItemCount()).isZero();
    }

    @Test
    void shouldComputeBlockedSinceForEarlyClaimRejectionDraftAndReadyToComplete() {
        // 企划 101 / 项目 501：
        // 第 1 阶段（翻译）于 5 天前完成 -> 第 2 阶段于 5 天前解锁
        // 第 2 阶段两个并行槽：
        //   - 槽 1（校对）：10 天前提前认领，未打回，1 天前存过草稿 -> blockedSince 应为 5 天前（解锁时间），草稿不影响停留时长
        //   - 槽 2（校对）：20 天前接取，2 天前被打回 -> blockedSince 应为 2 天前（打回时间），wasRejected = true
        LocalDateTime tenDaysAgo = now.minusDays(10);
        LocalDateTime fiveDaysAgo = now.minusDays(5);
        LocalDateTime twoDaysAgo = now.minusDays(2);
        LocalDateTime oneDayAgo = now.minusDays(1);
        LocalDateTime twentyDaysAgo = now.minusDays(20);

        List<WorkshopBlockerNodeRowBO> rows = List.of(
                nodeRow(101L, "星尘旅社", "漫画", 1L, 501L, "第 14 话",
                        1001L, "翻译", 1, 1, 2001L, TaskInstanceStatus.COMPLETED,
                        2L, twentyDaysAgo, fiveDaysAgo, null, twentyDaysAgo, fiveDaysAgo),
                nodeRow(101L, "星尘旅社", "漫画", 1L, 501L, "第 14 话",
                        1002L, "校对", 2, 1, 2002L, TaskInstanceStatus.CLAIMED,
                        3L, tenDaysAgo, null, oneDayAgo, twentyDaysAgo, oneDayAgo),
                nodeRow(101L, "星尘旅社", "漫画", 1L, 501L, "第 14 话",
                        1003L, "校对", 2, 2, 2003L, TaskInstanceStatus.CLAIMED,
                        4L, twentyDaysAgo, null, null, twentyDaysAgo, twoDaysAgo),
                // 企划 101 / 项目 502：所有任务 4 天前完成 -> 待标记完成
                nodeRow(101L, "星尘旅社", "漫画", 1L, 502L, "第 13 话",
                        1004L, "翻译", 1, 1, 2004L, TaskInstanceStatus.COMPLETED,
                        2L, tenDaysAgo, now.minusDays(4), null, tenDaysAgo, now.minusDays(4)),
                // 企划 102 / 项目 503：第 1 阶段无人接取，中途放弃（updatedAt = 3 天前，createdAt = 8 天前）
                nodeRow(102L, "雨夜书店", "轻小说", 9L, 503L, "第一章",
                        1005L, "翻译", 1, 1, 2005L, TaskInstanceStatus.PENDING,
                        null, null, null, null, now.minusDays(8), now.minusDays(3))
        );

        Map<Long, UserSummaryBO> users = Map.of(
                1L, new UserSummaryBO(1L, "leader1", "星野", null, 10L, "https://cdn/u1.png"),
                3L, new UserSummaryBO(3L, "u3", "阿橘", null, 30L, "https://cdn/u3.png"),
                4L, new UserSummaryBO(4L, "u4", "白茶", null, 40L, "https://cdn/u4.png"),
                9L, new UserSummaryBO(9L, "leader9", "", null, null, null)
        );

        WorkshopBlockerPageResultBO result = assembler.assemble(
                rows,
                Map.of(2003L, twoDaysAgo),
                users,
                Map.of(101L, "https://cdn/thumb-101.png"),
                defaultParams(),
                true,
                now);

        assertThat(result.total()).isEqualTo(2L);
        assertThat(result.summary().allItemCount()).isEqualTo(3);
        assertThat(result.summary().unclaimedItemCount()).isEqualTo(1);
        assertThat(result.summary().claimedStaleItemCount()).isEqualTo(1);
        assertThat(result.summary().readyToCompleteItemCount()).isEqualTo(1);

        // 默认 STALE_DESC：企划 101（最长 5 天）排在企划 102（最长 3 天）前面
        WorkshopBlockerProjectResultBO p1 = result.list().get(0);
        assertThat(p1.projectId()).isEqualTo(101L);
        assertThat(p1.mine()).isTrue();
        assertThat(p1.leaderNickname()).isEqualTo("星野");
        assertThat(p1.thumbnailUrl()).isEqualTo("https://cdn/thumb-101.png");
        assertThat(p1.maxStaleDays()).isEqualTo(5);

        WorkshopBlockerItemResultBO item501 = p1.items().get(0);
        assertThat(item501.itemId()).isEqualTo(501L);
        assertThat(item501.stageIndex()).isEqualTo(2);
        assertThat(item501.stageTotal()).isEqualTo(2);
        assertThat(item501.stageCompletedCount()).isEqualTo(0);
        assertThat(item501.stageNodeCount()).isEqualTo(2);
        assertThat(item501.allCompleted()).isFalse();
        assertThat(item501.slots()).hasSize(2);

        WorkshopBlockerSlotResultBO earlyClaimSlot = item501.slots().get(0);
        assertThat(earlyClaimSlot.instanceId()).isEqualTo(2002L);
        assertThat(earlyClaimSlot.blockedSince()).isEqualTo(fiveDaysAgo);
        assertThat(earlyClaimSlot.staleDays()).isEqualTo(5);
        assertThat(earlyClaimSlot.draftUpdatedAt()).isEqualTo(oneDayAgo);
        assertThat(earlyClaimSlot.slotIndex()).isEqualTo(1);
        assertThat(earlyClaimSlot.slotTotal()).isEqualTo(2);
        assertThat(earlyClaimSlot.wasRejected()).isFalse();

        WorkshopBlockerSlotResultBO rejectedSlot = item501.slots().get(1);
        assertThat(rejectedSlot.instanceId()).isEqualTo(2003L);
        assertThat(rejectedSlot.blockedSince()).isEqualTo(twoDaysAgo);
        assertThat(rejectedSlot.staleDays()).isEqualTo(2);
        assertThat(rejectedSlot.wasRejected()).isTrue();
        assertThat(rejectedSlot.slotIndex()).isEqualTo(2);
        assertThat(rejectedSlot.slotTotal()).isEqualTo(2);

        WorkshopBlockerItemResultBO item502 = p1.items().get(1);
        assertThat(item502.itemId()).isEqualTo(502L);
        assertThat(item502.allCompleted()).isTrue();
        assertThat(item502.maxStaleDays()).isEqualTo(4);
        assertThat(item502.slots()).singleElement().satisfies(slot -> {
            assertThat(slot.kind()).isEqualTo(WorkshopBlockerType.READY_TO_COMPLETE);
            assertThat(slot.instanceId()).isNull();
            assertThat(slot.staleDays()).isEqualTo(4);
        });

        // 企划 102：无人接取从 updatedAt（3 天前放弃回退）起算，负责人昵称为空时回退 username
        WorkshopBlockerProjectResultBO p2 = result.list().get(1);
        assertThat(p2.projectId()).isEqualTo(102L);
        assertThat(p2.mine()).isFalse();
        assertThat(p2.leaderNickname()).isEqualTo("leader9");
        assertThat(p2.maxStaleDays()).isEqualTo(3);
    }

    @Test
    void shouldFilterByMinStaleDaysOnlyRejectedBlockerTypeKeywordAndPaginate() {
        List<WorkshopBlockerNodeRowBO> rows = List.of(
                nodeRow(101L, "星尘旅社", "漫画", 1L, 501L, "第 1 话",
                        1001L, "翻译", 1, 1, 2001L, TaskInstanceStatus.CLAIMED,
                        3L, now.minusDays(8), null, null, now.minusDays(9), now.minusDays(8)),
                nodeRow(102L, "雨夜书店", "轻小说", 1L, 502L, "第 2 章",
                        1002L, "校对", 1, 1, 2002L, TaskInstanceStatus.PENDING,
                        null, null, null, null, now.minusDays(2), now.minusDays(2)),
                nodeRow(103L, "群青回廊", "漫画", 1L, 503L, "第 3 话",
                        1003L, "嵌字", 1, 1, 2003L, TaskInstanceStatus.CLAIMED,
                        4L, now.minusDays(15), null, null, now.minusDays(15), now.minusDays(15))
        );

        Map<Long, UserSummaryBO> users = Map.of(
                1L, new UserSummaryBO(1L, "leader1", "星野", null, null, null),
                3L, new UserSummaryBO(3L, "u3", "阿橘", null, null, null),
                4L, new UserSummaryBO(4L, "u4", "白茶", null, null, null)
        );

        // 筛选超 7 天 + 仅看曾打回 + 关键词匹配接取人「阿橘」
        WorkshopBlockerListParamsBO filteredParams = WorkshopBlockerListParamsBO.builder()
                .userId(1L)
                .orgId(1L)
                .scope(WorkshopBlockerScope.MINE)
                .blockerType(WorkshopBlockerType.CLAIMED_STALE)
                .minStaleDays(7)
                .onlyRejected(true)
                .keyword("阿橘")
                .sortBy(WorkshopBlockerSortBy.STALE_ASC)
                .page(new PageParamsBO(1, 8))
                .build();

        WorkshopBlockerPageResultBO filtered = assembler.assemble(
                rows,
                Map.of(2001L, now.minusDays(8)),
                users,
                Map.of(),
                filteredParams,
                false,
                now);

        assertThat(filtered.total()).isEqualTo(1L);
        assertThat(filtered.summary().allItemCount()).isEqualTo(1);
        assertThat(filtered.summary().claimedStaleItemCount()).isEqualTo(1);
        assertThat(filtered.list()).singleElement().satisfies(project ->
                assertThat(project.projectId()).isEqualTo(101L));

        // 测试正序 + 分页（pageSize = 1，第 2 页）
        WorkshopBlockerListParamsBO pagedParams = WorkshopBlockerListParamsBO.builder()
                .userId(1L)
                .orgId(1L)
                .scope(WorkshopBlockerScope.MINE)
                .blockerType(WorkshopBlockerType.ALL)
                .minStaleDays(0)
                .onlyRejected(false)
                .sortBy(WorkshopBlockerSortBy.STALE_ASC)
                .page(new PageParamsBO(2, 1))
                .build();

        WorkshopBlockerPageResultBO paged = assembler.assemble(
                rows,
                Map.of(),
                users,
                Map.of(),
                pagedParams,
                false,
                now);

        assertThat(paged.total()).isEqualTo(3L);
        assertThat(paged.list()).singleElement().satisfies(project ->
                assertThat(project.projectId()).isEqualTo(101L));

        // 越界页码返回空列表但保留 total；关键词不命中返回空
        WorkshopBlockerPageResultBO outOfRange = assembler.assemble(
                rows, Map.of(), users, Map.of(),
                WorkshopBlockerListParamsBO.builder()
                        .userId(1L).orgId(1L).scope(WorkshopBlockerScope.MINE)
                        .blockerType(WorkshopBlockerType.ALL).minStaleDays(0).onlyRejected(false)
                        .sortBy(WorkshopBlockerSortBy.STALE_DESC).page(new PageParamsBO(5, 8))
                        .build(),
                false, now);
        assertThat(outOfRange.total()).isEqualTo(3L);
        assertThat(outOfRange.list()).isEmpty();

        WorkshopBlockerPageResultBO unmatched = assembler.assemble(
                rows, Map.of(), users, Map.of(),
                WorkshopBlockerListParamsBO.builder()
                        .userId(1L).orgId(1L).scope(WorkshopBlockerScope.MINE)
                        .blockerType(WorkshopBlockerType.READY_TO_COMPLETE).minStaleDays(0).onlyRejected(false)
                        .keyword("不存在的关键词").sortBy(WorkshopBlockerSortBy.STALE_DESC).page(new PageParamsBO(1, 8))
                        .build(),
                false, now);
        assertThat(unmatched.total()).isZero();
        assertThat(unmatched.list()).isEmpty();

        // 关键词命中企划名但 blockerType 不匹配（命中 finalSlots.isEmpty() 与 matchesKeyword true 分支）
        WorkshopBlockerPageResultBO typeFilteredOut = assembler.assemble(
                rows, Map.of(), users, Map.of(),
                WorkshopBlockerListParamsBO.builder()
                        .userId(1L).orgId(1L).scope(WorkshopBlockerScope.MINE)
                        .blockerType(WorkshopBlockerType.READY_TO_COMPLETE).minStaleDays(0).onlyRejected(false)
                        .keyword("星尘旅社").sortBy(WorkshopBlockerSortBy.STALE_DESC).page(new PageParamsBO(1, 8))
                        .build(),
                false, now);
        assertThat(typeFilteredOut.total()).isZero();
        assertThat(typeFilteredOut.summary().allItemCount()).isEqualTo(1);

        // 未来时间兜底 0 小时，且全空时间节点也能正常回退 now（同时覆盖 null 默认筛选参数）
        WorkshopBlockerNodeRowBO futureRow = nodeRow(104L, "未来企划", "漫画", 1L, 504L, "预告",
                1004L, "翻译", 1, 1, 2004L, TaskInstanceStatus.COMPLETED,
                null, null, now.plusHours(2), null, null, null);
        WorkshopBlockerNodeRowBO nullTimeRow = nodeRow(105L, "无时间企划", "漫画", 1L, 505L, "序章",
                1005L, "翻译", 1, 1, 2005L, TaskInstanceStatus.COMPLETED,
                null, null, null, null, null, null);
        WorkshopBlockerPageResultBO futureResult = assembler.assemble(
                List.of(futureRow, nullTimeRow), Map.of(), users, Map.of(),
                WorkshopBlockerListParamsBO.builder()
                        .userId(1L).orgId(1L).page(new PageParamsBO(1, 8))
                        .build(),
                false, now);
        assertThat(futureResult.total()).isEqualTo(2L);
        assertThat(futureResult.list().get(0).maxStaleHours()).isZero();
        assertThat(futureResult.list().get(1).maxStaleHours()).isZero();
    }

    @Test
    void shouldFilterByAssigneeIdMatchingOnlyClaimedAssigneeAndNotProjectLeader() {
        List<WorkshopBlockerNodeRowBO> rows = List.of(
                // 企划 101（负责人=1）：项目 501 有两个已接取槽位，分别由组员 3（停留 3 天）和组员 4（停留 10 天）接取
                nodeRow(101L, "星尘旅社", "漫画", 1L, 501L, "第 1 话",
                        1001L, "翻译", 1, 1, 2001L, TaskInstanceStatus.CLAIMED,
                        3L, now.minusDays(3), null, null, now.minusDays(4), now.minusDays(3)),
                nodeRow(101L, "星尘旅社", "漫画", 1L, 501L, "第 1 话",
                        1002L, "校对", 1, 2, 2002L, TaskInstanceStatus.CLAIMED,
                        4L, now.minusDays(10), null, null, now.minusDays(10), now.minusDays(10)),
                // 企划 102（负责人=3）：项目 502 当前阶段由组员 4 接取，组员 3 只是负责人而不是接取者
                nodeRow(102L, "雨夜书店", "漫画", 3L, 502L, "第 2 话",
                        1003L, "嵌字", 1, 1, 2003L, TaskInstanceStatus.CLAIMED,
                        4L, now.minusDays(6), null, null, now.minusDays(6), now.minusDays(6)),
                // 企划 103（负责人=3）：项目 503 无人接取
                nodeRow(103L, "群青回廊", "漫画", 3L, 503L, "第 3 话",
                        1004L, "翻译", 1, 1, 2004L, TaskInstanceStatus.PENDING,
                        null, null, null, null, now.minusDays(5), now.minusDays(5))
        );

        Map<Long, UserSummaryBO> users = Map.of(
                1L, new UserSummaryBO(1L, "leader1", "星野", null, null, null),
                3L, new UserSummaryBO(3L, "u3", "阿橘", null, null, null),
                4L, new UserSummaryBO(4L, "u4", "白茶", null, null, null)
        );

        WorkshopBlockerPageResultBO result = assembler.assemble(
                rows,
                Map.of(),
                users,
                Map.of(),
                WorkshopBlockerListParamsBO.builder()
                        .userId(1L)
                        .orgId(1L)
                        .scope(WorkshopBlockerScope.ORG)
                        .blockerType(WorkshopBlockerType.CLAIMED_STALE)
                        .assigneeId(3L)
                        .minStaleDays(0)
                        .onlyRejected(false)
                        .sortBy(WorkshopBlockerSortBy.STALE_DESC)
                        .page(new PageParamsBO(1, 8))
                        .build(),
                true,
                now);

        // 顶部汇总仍反映公共筛选条件下的各阻塞类型项目数
        assertThat(result.summary().allItemCount()).isEqualTo(3);
        assertThat(result.summary().claimedStaleItemCount()).isEqualTo(2);
        assertThat(result.summary().unclaimedItemCount()).isEqualTo(1);

        // 列表只命中企划 101 中由组员 3 接取的槽位，不命中仅由组员 3 负责的企划 102/103
        assertThat(result.total()).isEqualTo(1L);
        assertThat(result.list()).singleElement().satisfies(project -> {
            assertThat(project.projectId()).isEqualTo(101L);
            assertThat(project.maxStaleDays()).isEqualTo(3);
            assertThat(project.items()).singleElement().satisfies(item -> {
                assertThat(item.itemId()).isEqualTo(501L);
                assertThat(item.maxStaleDays()).isEqualTo(3);
                assertThat(item.slots()).singleElement().satisfies(slot -> {
                    assertThat(slot.instanceId()).isEqualTo(2001L);
                    assertThat(slot.assigneeId()).isEqualTo(3L);
                });
            });
        });

        // 无人接取类型即使传了 assigneeId 也不会命中任何项
        WorkshopBlockerPageResultBO unclaimedWithAssignee = assembler.assemble(
                rows,
                Map.of(),
                users,
                Map.of(),
                WorkshopBlockerListParamsBO.builder()
                        .userId(1L)
                        .orgId(1L)
                        .scope(WorkshopBlockerScope.ORG)
                        .blockerType(WorkshopBlockerType.UNCLAIMED)
                        .assigneeId(3L)
                        .minStaleDays(0)
                        .onlyRejected(false)
                        .sortBy(WorkshopBlockerSortBy.STALE_DESC)
                        .page(new PageParamsBO(1, 8))
                        .build(),
                true,
                now);
        assertThat(unclaimedWithAssignee.total()).isZero();
        assertThat(unclaimedWithAssignee.list()).isEmpty();
    }

    private WorkshopBlockerListParamsBO defaultParams() {
        return WorkshopBlockerListParamsBO.builder()
                .userId(1L)
                .orgId(1L)
                .scope(WorkshopBlockerScope.ORG)
                .blockerType(WorkshopBlockerType.ALL)
                .minStaleDays(0)
                .onlyRejected(false)
                .sortBy(WorkshopBlockerSortBy.STALE_DESC)
                .page(new PageParamsBO(1, 8))
                .build();
    }

    private WorkshopBlockerNodeRowBO nodeRow(
            Long projectId,
            String projectTitle,
            String typeName,
            Long leaderId,
            Long itemId,
            String itemTitle,
            Long nodeId,
            String nodeName,
            Integer sort,
            Integer parallelSort,
            Long instanceId,
            TaskInstanceStatus status,
            Long assigneeId,
            LocalDateTime claimedAt,
            LocalDateTime completedAt,
            LocalDateTime draftUpdatedAt,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
        return WorkshopBlockerNodeRowBO.builder()
                .projectId(projectId)
                .projectTitle(projectTitle)
                .typeName(typeName)
                .leaderId(leaderId)
                .itemId(itemId)
                .itemTitle(itemTitle)
                .nodeId(nodeId)
                .nodeName(nodeName)
                .sort(sort)
                .parallelSort(parallelSort)
                .instanceId(instanceId)
                .status(status)
                .assigneeId(assigneeId)
                .claimedAt(claimedAt)
                .completedAt(completedAt)
                .draftUpdatedAt(draftUpdatedAt)
                .createdAt(createdAt)
                .updatedAt(updatedAt)
                .build();
    }
}
