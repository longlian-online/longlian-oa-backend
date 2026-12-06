package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import online.longlian.app.common.annotation.JsonLongIdString;

import java.time.LocalDateTime;

/**
 * 开放面我的提交历史条目（按任务实例聚合）。字段冻结：只增不删。
 */
@Data
@Schema(description = "开放接口我的提交历史条目")
public class OpenMySubmissionVO {

    @JsonLongIdString
    @Schema(type = "string", description = "任务实例ID")
    private Long taskInstanceId;

    @JsonLongIdString
    @Schema(type = "string", description = "所属项目ID")
    private Long itemId;

    @Schema(description = "所属项目标题")
    private String itemTitle;

    @JsonLongIdString
    @Schema(type = "string", description = "所属企划ID")
    private Long projectId;

    @Schema(description = "所属企划标题")
    private String projectName;

    @Schema(description = "任务节点名")
    private String nodeName;

    @Schema(description = "当前用户在该任务下最近一次提交时间")
    private LocalDateTime latestSubmittedAt;

    @Schema(description = "当前用户在该任务下的提交次数")
    private int submissionCount;

    @Schema(description = "当前用户在该任务下的最新版本号")
    private int latestVersionNo;
}
