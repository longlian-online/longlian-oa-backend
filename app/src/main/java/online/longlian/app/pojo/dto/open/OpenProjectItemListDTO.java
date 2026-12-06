package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;
import online.longlian.common.enumeration.ItemStatus;

@Data
@Schema(description = "企划下项目键集列表请求")
public class OpenProjectItemListDTO {

    @Size(max = 100, message = "搜索关键词长度不能超过100")
    @Schema(description = "搜索关键词（匹配项目标题）")
    private String keyword;

    @Schema(description = "项目状态筛选：IN_PROGRESS-进行中，COMPLETED-已完成")
    private ItemStatus status;

    @Schema(description = "每页数量，默认 50，上限 200")
    @Min(1)
    @Max(200)
    private Integer limit;

    @Schema(description = "上一页返回的游标，首页不传")
    private String cursor;

    @Schema(description = "增量拉取起点，格式 yyyy-MM-dd HH:mm:ss，可单独或与游标组合使用")
    private String updatedSince;
}
