package online.longlian.app.pojo.vo.app;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "当前用户对任务实例可执行的操作能力")
public record TaskInstanceCapabilitiesVO(
        @Schema(description = "是否可接取任务")
        boolean canClaim,
        @Schema(description = "是否可提交成果")
        boolean canSubmit,
        @Schema(description = "是否可暂存草稿")
        boolean canSaveDraft,
        @Schema(description = "是否可放弃自己接取的任务")
        boolean canAbandon,
        @Schema(description = "是否可重置自己已完成的提交")
        boolean canReset,
        @Schema(description = "是否可打回已完成的提交（负责人/代管或紧邻下一阶段执行人）")
        boolean canReject,
        @Schema(description = "是否可由负责人/代管取消他人的接取")
        boolean canCancelClaim,
        @Schema(description = "是否可由负责人/代管分配执行人")
        boolean canAssign,
        @Schema(description = "是否可由负责人/代管代提交")
        boolean canProxySubmit
) {
}
