package online.longlian.app.pojo.bo.webhook;

import lombok.Builder;

@Builder
public record WebhookTestResultBO(
        boolean success,
        Integer httpStatus,
        Integer durationMs,
        String responseSnippet,
        String errorMessage
) {
}
