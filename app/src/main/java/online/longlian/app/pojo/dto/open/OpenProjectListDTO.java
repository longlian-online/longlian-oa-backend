package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;
import online.longlian.common.enumeration.ProjectStatus;

@Data
@Schema(description = "企划游标列表请求")
public class OpenProjectListDTO {

    @Size(max = 100, message = "搜索关键词长度不能超过100")
    @Schema(description = "搜索关键词（匹配企划标题、别名、标签键值及自定义字段，支持简繁体）")
    private String keyword;

    @Schema(description = "企划状态筛选：IN_PROGRESS-进行中，COMPLETED-已完成，ARCHIVED-已归档")
    private ProjectStatus status;

    @Positive(message = "企划类型ID必须为正整数")
    @Schema(type = "string", description = "企划类型ID筛选")
    private Long typeId;

    @Schema(description = "是否仅查询当前密钥用户担任负责人的企划")
    private Boolean onlyLeader;

    @Schema(description = "是否按当前密钥用户个人工坊筛选（true-仅在工坊内，false-仅不在工坊内，不传不过滤）")
    private Boolean inWorkshop;

    @Schema(description = "每页数量，默认 50，上限 200")
    @Min(1)
    @Max(200)
    private Integer limit;

    @Schema(description = "上一页返回的游标，首页不传")
    private String cursor;

    @Schema(description = "增量拉取起点，格式 yyyy-MM-dd HH:mm:ss，可单独或与游标组合使用")
    private String updatedSince;
}
