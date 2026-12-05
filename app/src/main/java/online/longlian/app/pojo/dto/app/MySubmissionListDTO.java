package online.longlian.app.pojo.dto.app;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.common.enumeration.TaskSubmissionStatus;

@Data
@Schema(description = "我的历史提交查询参数")
public class MySubmissionListDTO {

    @Schema(description = "提交状态筛选：SUBMITTED-已提交，REJECTED-已打回，RESET-已重置；不传表示全部")
    private TaskSubmissionStatus status;

    @Size(max = 100, message = "搜索关键词不能超过100个字符")
    @Schema(description = "关键词（匹配企划名、项目名、任务节点名）")
    private String keyword;

    @Min(value = 1, message = "页码不能小于1")
    @Schema(description = "当前页码，默认 1")
    private Integer pageNum = 1;

    @Min(value = 1, message = "每页条数最小为1")
    @Max(value = 50, message = "每页条数最大为50")
    @Schema(description = "每页条数，默认 10")
    private Integer pageSize = 10;

    @Schema(description = "按提交时间排序：DESC-最近提交（默认），ASC-最早提交")
    private SortDirection sortDirection = SortDirection.DESC;
}
