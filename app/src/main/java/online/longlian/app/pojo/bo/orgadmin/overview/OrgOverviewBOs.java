package online.longlian.app.pojo.bo.orgadmin.overview;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.enumeration.OrgOverviewMemberLoadState;
import online.longlian.app.common.enumeration.OrgOverviewMemberSortBy;
import online.longlian.app.pojo.bo.common.PageParamsBO;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 组织协作概况领域 BO 集合。
 * MyBatis XML 映射行类使用标准可变 POJO（含无参构造），服务与用例返回值使用不可变 record。
 */
public final class OrgOverviewBOs {

    private OrgOverviewBOs() {
    }

    public record OverviewQueryBO(
            Long orgId,
            LocalDate startDate,
            LocalDate endDate,
            Long typeId
    ) {
    }

    public record MemberListQueryBO(
            Long orgId,
            LocalDate startDate,
            LocalDate endDate,
            Long typeId,
            Long baseTaskId,
            OrgOverviewMemberLoadState loadState,
            String keyword,
            OrgOverviewMemberSortBy sortBy,
            PageParamsBO page
    ) {
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ItemPeriodRowBO {
        private Long itemId;
        private Long projectId;
        private Integer status;
        private LocalDateTime createdAt;
        private LocalDateTime completedAt;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CompletedTaskRowBO {
        private Long instanceId;
        private Long itemId;
        private Long projectId;
        private Long baseTaskId;
        private String baseTaskName;
        private Integer stageSort;
        private Long assigneeId;
        private LocalDateTime claimedAt;
        private LocalDateTime completedAt;
        private LocalDateTime createdAt;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ItemStageCompletedTimeBO {
        private Long itemId;
        private Integer stageSort;
        private LocalDateTime maxCompletedAt;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ActiveFlowNodeRowBO {
        private Long instanceId;
        private Long itemId;
        private Long projectId;
        private Long nodeId;
        private Long baseTaskId;
        private Integer stageSort;
        private Integer status;
        private Integer projectStatus;
        private Integer itemStatus;
        private Long assigneeId;
        private LocalDateTime claimedAt;
        private LocalDateTime completedAt;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UserFixedCountRowBO {
        private Long userId;
        private int count;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class EnabledMemberRowBO {
        private Long memberId;
        private Long userId;
        private LocalDateTime lastSubmittedAt;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OptionRowBO {
        private Long id;
        private String name;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class BaseTaskOptionRowBO {
        private Long id;
        private String name;
        private String icon;
    }

    public record TrendPointResultBO(
            String label,
            LocalDate startDate,
            LocalDate endDate,
            int completedTaskCount,
            int createdItemCount,
            int completedItemCount
    ) {
    }

    public record SummaryResultBO(
            LocalDate startDate,
            LocalDate endDate,
            int days,
            int completedItemCount,
            int createdItemCount,
            Double avgItemCompletionDays,
            int completedTaskCount,
            int touchedProjectCount,
            Integer firstPassRate,
            int unclaimedSlotCount,
            int staleOver7DaysCount,
            int activeMemberCount,
            int enabledMemberCount,
            List<TrendPointResultBO> trend,
            List<OptionRowBO> projectTypes
    ) {
    }

    public record BaseTaskResultBO(
            Long baseTaskId,
            String name,
            String icon,
            int unclaimedCount,
            int inProgressCount,
            int activeMemberCount,
            int holdingMemberCount,
            int completedCount,
            Double medianDurationDays,
            Integer firstPassRate,
            boolean singleContributor
    ) {
    }

    public record MemberLoadCountsBO(
            int allCount,
            int submittableCount,
            int waitingOnlyCount,
            int idleCount
    ) {
    }

    public record MemberTaskCountBO(
            Long baseTaskId,
            String baseTaskName,
            int count
    ) {
    }

    public record MemberResultBO(
            Long memberId,
            Long userId,
            String nickname,
            String username,
            String avatarUrl,
            int submittableCount,
            int waitingCount,
            int totalClaimedCount,
            Integer maxStaleDays,
            int fixedAssignmentCount,
            int periodCompletedCount,
            List<MemberTaskCountBO> taskBreakdown,
            LocalDateTime lastSubmittedAt
    ) {
    }

    public record MemberPageResultBO(
            MemberLoadCountsBO counts,
            long total,
            List<MemberResultBO> list
    ) {
    }
}
