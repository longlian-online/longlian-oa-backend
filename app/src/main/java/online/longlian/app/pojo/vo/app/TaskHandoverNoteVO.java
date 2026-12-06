package online.longlian.app.pojo.vo.app;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

@Schema(description = "上一阶段任务交接备注")
public record TaskHandoverNoteVO(
        @Schema(description = "来源任务实例ID") String taskInstanceId,
        @Schema(description = "来源任务名称") String taskName,
        @Schema(description = "提交人") TaskSubmissionVersionVO.TaskParticipantVO submitter,
        @Schema(description = "提交时间") LocalDateTime submittedAt,
        @Schema(description = "交接备注内容") String handoverNote
) {
}
