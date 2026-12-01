package online.longlian.app.infra.webhook;

/**
 * Webhook HTTP 投递响应摘要。
 */
public record WebhookHttpResult(
        int statusCode,
        int durationMs,
        String responseSnippet
) {
    public boolean is2xx() {
        return statusCode >= 200 && statusCode < 300;
    }

    public boolean isRetryableStatus() {
        return statusCode == 408 || statusCode == 429 || statusCode >= 500;
    }
}
