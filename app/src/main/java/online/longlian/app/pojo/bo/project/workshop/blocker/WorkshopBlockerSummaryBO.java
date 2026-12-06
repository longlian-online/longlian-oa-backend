package online.longlian.app.pojo.bo.project.workshop.blocker;

public record WorkshopBlockerSummaryBO(
        int allItemCount,
        int unclaimedItemCount,
        int claimedStaleItemCount,
        int readyToCompleteItemCount
) {
}
