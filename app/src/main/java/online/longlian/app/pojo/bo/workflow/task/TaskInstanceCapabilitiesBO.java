package online.longlian.app.pojo.bo.workflow.task;

/**
 * 当前用户对单个任务实例可执行的操作能力集合。
 */
public record TaskInstanceCapabilitiesBO(
        boolean canClaim,
        boolean canSubmit,
        boolean canSaveDraft,
        boolean canAbandon,
        boolean canReset,
        boolean canReject,
        boolean canCancelClaim,
        boolean canAssign,
        boolean canProxySubmit
) {
}
