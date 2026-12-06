package online.longlian.app.pojo.bo.project.workshop.blocker;

public record WorkshopBlockerSummaryBO(
        int allItemCount,
        int unclaimedItemCount,
        int claimedStaleItemCount,
        int readyToCompleteItemCount
) {
    public static WorkshopBlockerSummaryBO empty() {
        return new WorkshopBlockerSummaryBO(0, 0, 0, 0);
    }
}
