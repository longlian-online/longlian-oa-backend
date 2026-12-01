package online.longlian.common.enumeration;

import lombok.AllArgsConstructor;
import lombok.Getter;
import online.longlian.common.annotation.ModelEnum;

@Getter
@AllArgsConstructor
@ModelEnum(model = "webhook_endpoint", field = "status")
public enum WebhookEndpointStatus implements CodeEnum {
    DISABLED(0, "停用"),
    ENABLED(1, "启用"),
    CIRCUIT_OPEN(2, "连续失败熔断");

    private final Integer code;
    private final String desc;
}
