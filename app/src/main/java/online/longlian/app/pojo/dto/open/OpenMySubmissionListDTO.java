package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
@Schema(description = "我的提交历史键集列表请求")
public class OpenMySubmissionListDTO {

    @Size(max = 100, message = "搜索关键词长度不能超过100")
    @Schema(description = "搜索关键词（匹配企划名、项目名、任务节点名）")
    private String keyword;

    @Schema(description = "每页数量，默认 50，上限 200")
    @Min(1)
    @Max(200)
    private Integer limit;

    @Schema(description = "上一页返回的游标，首页不传")
    private String cursor;

    @Schema(description = "增量拉取起点（按最近提交时间过滤），格式 yyyy-MM-dd HH:mm:ss")
    private String updatedSince;
}
