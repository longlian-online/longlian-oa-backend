package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import online.longlian.app.common.annotation.JsonLongIdString;
import online.longlian.common.enumeration.ItemStatus;

import java.time.LocalDateTime;

/**
 * 开放面企划下项目条目。字段冻结：只增不删；不含节点结构（走任务流接口）。
 */
@Data
@Schema(description = "开放接口项目条目")
public class OpenProjectItemVO {

    @JsonLongIdString
    @Schema(type = "string", description = "项目ID")
    private Long id;

    @Schema(description = "项目标题")
    private String title;

    @Schema(description = "状态：IN_PROGRESS-进行中，COMPLETED-已完成")
    private ItemStatus status;

    @Schema(description = "当前推进到的节点名，无任务节点时为空")
    private String currentNodeName;

    @Schema(description = "完成节点占比（0-100）")
    private Integer progressPercent;

    @Schema(description = "是否已有提交记录（含已打回/已重置）")
    private Boolean hasSubmissionRecord;

    @Schema(description = "项目在企划内的排序值")
    private Long sort;

    @JsonLongIdString
    @Schema(type = "string", description = "来源工作流模板ID，未绑定为空")
    private Long taskTemplateId;

    @Schema(description = "项目完成时间，进行中为空")
    private LocalDateTime completedAt;

    @Schema(description = "创建时间")
    private LocalDateTime createdAt;

    @Schema(description = "更新时间，作为增量拉取依据")
    private LocalDateTime updatedAt;
}
