package online.longlian.app.common.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * SMTP 邮件投递与会话复用配置。
 */
@Data
@Component
@ConfigurationProperties(prefix = "longlian.mail")
public class SmtpMailProperties {

    /**
     * 全局最大并发 SMTP 连接数（限制虚拟线程对企业邮的瞬时并发握手）。
     */
    private int maxConnections = 2;

    /**
     * 获取 SMTP 连接许可的最大等待时间（毫秒）。
     */
    private long acquireTimeoutMs = 15_000L;

    /**
     * 空闲 SMTP 连接自动关闭时间（毫秒），波次结束后自动释放，平时保持零连接。
     */
    private long idleTimeoutMs = 10_000L;

    /**
     * 单条 SMTP 连接连续投递的最大邮件封数，达到后自动轮换新连接。
     */
    private int maxMessagesPerConnection = 30;

    /**
     * 单条 SMTP 连接的最大存活时长（毫秒），达到后自动轮换新连接。
     */
    private long maxConnectionLifetimeMs = 60_000L;

    /**
     * 单封邮件（To + CC + BCC）允许的最大收件人数量，超出时自动按分片投递。
     */
    private int maxRecipientsPerMail = 25;
}
