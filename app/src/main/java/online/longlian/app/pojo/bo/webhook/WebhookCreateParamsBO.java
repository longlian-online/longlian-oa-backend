package online.longlian.app.pojo.bo.webhook;

import lombok.Builder;

import java.util.List;

@Builder
public record WebhookCreateParamsBO(
        Long orgId,
        Long creatorId,
        String name,
        String url,
        List<String> events
) {
}
