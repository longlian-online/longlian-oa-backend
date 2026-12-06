package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;
import online.longlian.common.enumeration.Status;

/**
 * 开放面流程模板节点选项。字段冻结：只增不删。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口流程模板节点")
public class OpenTaskTemplateNodeVO {

    @JsonLongIdString
    @Schema(type = "string", description = "原子任务ID")
    private Long baseTaskId;

    @Schema(description = "原子任务名称")
    private String baseTaskName;

    @Schema(description = "原子任务状态")
    private Status baseTaskStatus;

    @Schema(description = "阶段序号")
    private Integer sort;

    @Schema(description = "阶段内并行序号")
    private Integer parallelSort;
}
