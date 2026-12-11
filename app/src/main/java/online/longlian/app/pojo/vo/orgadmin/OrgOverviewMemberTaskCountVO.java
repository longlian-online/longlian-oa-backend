package online.longlian.app.pojo.vo.orgadmin;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "成员本期各任务定义完成计数")
public class OrgOverviewMemberTaskCountVO {

    @JsonLongIdString
    @Schema(type = "string", description = "任务定义ID")
    private Long baseTaskId;

    @Schema(description = "任务定义名称")
    private String baseTaskName;

    @Schema(description = "本期完成数")
    private int count;
}
