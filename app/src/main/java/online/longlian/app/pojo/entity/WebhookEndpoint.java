package online.longlian.app.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.WebhookEndpointStatus;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * <p>
 * 组织级 Webhook 订阅端点表
 * </p>
 *
 * @author longlian
 * @since 
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("webhook_endpoint")
public class WebhookEndpoint implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 端点ID
     */
    @TableId("id")
    private Long id;

    /**
     * 所属组织ID
     */
    @TableField("org_id")
    private Long orgId;

    /**
     * 端点名称
     */
    @TableField("name")
    private String name;

    /**
     * 投递地址
     */
    @TableField("url")
    private String url;

    /**
     * 是否允许 HTTP 协议（0-仅 HTTPS 443，1-允许 HTTP 及自定义端口）
     */
    @TableField("allow_http")
    private Boolean allowHttp;

    /**
     * HMAC-SHA256 签名密钥（AES-GCM 加密存储）
     */
    @TableField("secret_encrypted")
    private String secretEncrypted;

    /**
     * 状态 1-启用 0-停用 2-连续失败熔断
     */
    @TableField("status")
    private WebhookEndpointStatus status;

    /**
     * 连续失败次数
     */
    @TableField("consecutive_failures")
    private Integer consecutiveFailures;

    /**
     * 本轮连续失败首次发生时间，任一投递成功时清零
     */
    @TableField("first_failure_at")
    private LocalDateTime firstFailureAt;

    /**
     * 最近一次投递时间
     */
    @TableField("last_delivered_at")
    private LocalDateTime lastDeliveredAt;

    /**
     * 最近一次 HTTP 状态码
     */
    @TableField("last_status_code")
    private Integer lastStatusCode;

    /**
     * 创建人ID
     */
    @TableField("creator_id")
    private Long creatorId;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;

    /**
     * 软删除时间
     */
    @TableField("deleted_at")
    private LocalDateTime deletedAt;
}
