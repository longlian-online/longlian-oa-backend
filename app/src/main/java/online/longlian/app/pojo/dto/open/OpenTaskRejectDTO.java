package online.longlian.app.pojo.dto.open;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
@Schema(description = "开放接口打回任务请求")
public class OpenTaskRejectDTO {

    @NotNull(message = "任务修订号不能为空")
    @PositiveOrZero(message = "任务修订号不能为负数")
    @Schema(description = "当前任务 revision，乐观锁校验", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long expectedRevision;

    @NotBlank(message = "打回意见不能为空")
    @Size(max = 500, message = "打回意见不能超过 500 个字符")
    @Schema(description = "打回意见", requiredMode = Schema.RequiredMode.REQUIRED)
    private String reviewComment;

    public void setReviewComment(String reviewComment) {
        this.reviewComment = reviewComment == null ? null : reviewComment.trim();
    }
}
