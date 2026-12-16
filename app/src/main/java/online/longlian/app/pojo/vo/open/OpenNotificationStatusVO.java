package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口收件箱未读状态")
public class OpenNotificationStatusVO {

    @Schema(description = "当前密钥用户在当前组织内是否有未读通知")
    private boolean hasUnread;
}
