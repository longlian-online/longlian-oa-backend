package online.longlian.app.pojo.dto.orgadmin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class OrgWebhookUpdateDTO {

    @NotBlank(message = "端点名称不能为空")
    @Size(max = 50, message = "端点名称最多 50 个字符")
    private String name;

    @NotBlank(message = "投递地址不能为空")
    @Size(max = 500, message = "投递地址最多 500 个字符")
    private String url;

    private Boolean allowHttp;

    @NotEmpty(message = "请至少选择一个订阅事件")
    @Size(max = 50, message = "订阅事件数量超出限制")
    private List<String> events;

    private Boolean enabled;
}
