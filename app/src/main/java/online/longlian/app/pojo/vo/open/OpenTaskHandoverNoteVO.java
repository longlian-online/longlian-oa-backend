package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口上一阶段任务交接备注")
public class OpenTaskHandoverNoteVO {

    @JsonLongIdString
    @Schema(type = "string", description = "来源任务实例ID")
    private Long taskInstanceId;

    @Schema(description = "来源任务节点名称")
    private String taskName;

    @Schema(description = "提交人摘要")
    private OpenUserRefVO submitter;

    @Schema(description = "提交时间")
    private LocalDateTime submittedAt;

    @Schema(description = "交接备注文本")
    private String handoverNote;
}
