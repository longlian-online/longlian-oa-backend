package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import online.longlian.app.common.annotation.JsonLongIdString;
import online.longlian.common.enumeration.ItemStatus;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 开放面项目任务流。字段冻结：只增不删。
 */
@Data
@Schema(description = "开放接口项目任务流")
public class OpenItemFlowVO {

    @JsonLongIdString
    @Schema(type = "string", description = "项目ID")
    private Long itemId;

    @Schema(description = "项目标题")
    private String itemTitle;

    @JsonLongIdString
    @Schema(type = "string", description = "所属企划ID")
    private Long projectId;

    @Schema(description = "所属企划标题")
    private String projectTitle;

    @Schema(description = "项目状态：IN_PROGRESS-进行中，COMPLETED-已完成")
    private ItemStatus status;

    @Schema(description = "完成时间，进行中为空")
    private LocalDateTime completedAt;

    @Schema(description = "是否已有提交记录")
    private Boolean hasSubmissionRecord;

    @Schema(description = "节点列表，按阶段与并行组顺序")
    private List<OpenItemFlowNodeVO> nodes;
}
