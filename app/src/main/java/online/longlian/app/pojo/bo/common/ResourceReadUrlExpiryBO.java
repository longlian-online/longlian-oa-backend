package online.longlian.app.pojo.bo.common;

import java.time.LocalDateTime;

/**
 * 带明确过期时间的资源读取链接。
 */
public record ResourceReadUrlExpiryBO(String readUrl, LocalDateTime expireAt) {
}
