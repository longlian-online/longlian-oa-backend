package online.longlian.app.pojo.bo.webhook;

import lombok.Builder;

import java.util.List;

@Builder
public record WebhookUpdateParamsBO(
        Long orgId,
        Long endpointId,
        String name,
        String url,
        Boolean allowHttp,
        List<String> events,
        Boolean enabled
) {
}
