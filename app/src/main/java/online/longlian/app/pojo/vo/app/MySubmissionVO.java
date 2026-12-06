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
@Schema(description = "我的历史任务条目（按任务实例聚合，展开查看该任务的全部提交记录）")
public class MySubmissionVO {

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

    @Schema(description = "该任务最近一次提交时间")
    private LocalDateTime latestSubmittedAt;

    @Schema(description = "该任务的提交次数")
    private int submissionCount;

    @Schema(description = "该任务下当前用户的提交记录列表（按版本号倒序）")
    private List<SubmissionEntryVO> submissions;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "历史任务下的单条提交记录")
    public static class SubmissionEntryVO {

        @JsonLongIdString
        @Schema(type = "string", description = "提交记录ID")
        private Long submissionId;

        @Schema(description = "提交版本号，任务实例内从 1 递增")
        private Integer versionNo;

        @Schema(description = "提交时间")
        private LocalDateTime submittedAt;

        @Schema(description = "审校/打回时间（有意见时返回）")
        private LocalDateTime reviewedAt;

        @Schema(description = "审校/打回人（有意见时返回）")
        private TaskSubmissionVersionVO.TaskParticipantVO reviewer;

        @Schema(description = "审校/打回意见（非空时返回）")
        private String reviewComment;

        @Schema(description = "按表单快照顺序组装的字段与附件展示（不含读取链接）")
        private List<TaskInstanceDetailVO.TaskDisplayFieldVO> fields;

        @Schema(description = "存量内容无法解析时为 true，不影响其他记录展示")
        private boolean unreadable;
    }
}
