package online.longlian.app.pojo.vo.app;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "我的历史提交条目")
public class MySubmissionVO {

    @JsonLongIdString
    @Schema(type = "string", description = "提交记录ID")
    private Long submissionId;

    @JsonLongIdString
    @Schema(type = "string", description = "任务实例ID")
    private Long instanceId;

    @JsonLongIdString
    @Schema(type = "string", description = "项目ID")
    private Long itemId;

    @JsonLongIdString
    @Schema(type = "string", description = "企划ID")
    private Long projectId;

    @Schema(description = "企划名")
    private String projectName;

    @Schema(description = "项目名")
    private String itemTitle;

    @Schema(description = "任务节点名称")
    private String nodeName;

    @Schema(description = "阶段序号（节点 sort）")
    private Integer stageSort;

    @Schema(description = "本节点在所属阶段并行组中的位次（1 开始）")
    private Integer slotIndex;

    @Schema(description = "所属阶段的任务节点数")
    private Integer slotTotal;

    @Schema(description = "同名节点跨阶段时的阶段位次（1 开始）；名称只出现在一个阶段时为 null")
    private Integer serialStep;

    @Schema(description = "提交版本号，任务实例内从 1 递增")
    private Integer versionNo;

    @Schema(description = "提交状态：SUBMITTED / REJECTED / RESET")
    private String status;

    @Schema(description = "提交时间")
    private LocalDateTime submittedAt;

    @Schema(description = "打回时间（仅 REJECTED 状态有值）")
    private LocalDateTime reviewedAt;

    @Schema(description = "打回人（仅 REJECTED 状态有值）")
    private TaskSubmissionVersionVO.TaskParticipantVO reviewer;

    @Schema(description = "打回意见（仅 REJECTED 状态有值）")
    private String reviewComment;

    @Schema(description = "按表单快照顺序组装的字段与附件展示（不含读取链接）")
    private List<TaskInstanceDetailVO.TaskDisplayFieldVO> fields;

    @Schema(description = "存量内容无法解析时为 true，不影响其他记录展示")
    private boolean unreadable;
}
