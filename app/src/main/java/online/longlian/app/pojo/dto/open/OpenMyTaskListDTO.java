package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import lombok.Data;
import online.longlian.app.common.enumeration.MyTaskBucket;

@Data
@Schema(description = "我的待办键集列表请求")
public class OpenMyTaskListDTO {

    @Schema(description = "分组：SUBMITTABLE-可提交，WAITING-等前置；不传返回全部")
    private MyTaskBucket bucket;

    @Positive(message = "企划ID必须为正整数")
    @Schema(type = "string", description = "企划ID筛选")
    private Long projectId;

    @Positive(message = "原子任务ID必须为正整数")
    @Schema(type = "string", description = "原子任务ID筛选")
    private Long baseTaskId;

    @Schema(description = "每页数量，默认 50，上限 200")
    @Min(1)
    @Max(200)
    private Integer limit;

    @Schema(description = "上一页返回的游标，首页不传")
    private String cursor;
}
