package online.longlian.app.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.WebhookDeliveryStatus;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * <p>
 * Webhook 投递记录表
 * </p>
 *
 * @author longlian
 * @since 
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("webhook_delivery")
@ApiModel(value = "WebhookDelivery对象", description = "Webhook 投递记录表")
public class WebhookDelivery implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 投递记录ID
     */
    @TableId("id")
    @ApiModelProperty("投递记录ID")
    private Long id;

    /**
     * 所属组织ID
     */
    @TableField("org_id")
    @ApiModelProperty("所属组织ID")
    private Long orgId;

    /**
     * 目标端点ID
     */
    @TableField("endpoint_id")
    @ApiModelProperty("目标端点ID")
    private Long endpointId;

    /**
     * 关联领域事件ID
     */
    @ApiModelProperty("关联领域事件ID")
    @TableField("domain_event_id")
    private Long domainEventId;

    /**
     * 冗余事件类型（便于投递日志按类型筛选）
     */
    @TableField("event_type")
    @ApiModelProperty("冗余事件类型（便于投递日志按类型筛选）")
    private String eventType;

    /**
     * 1-PENDING 2-PROCESSING 3-SENT 4-FAILED 5-SKIPPED
     */
    @TableField("status")
    @ApiModelProperty("1-PENDING 2-PROCESSING 3-SENT 4-FAILED 5-SKIPPED")
    private WebhookDeliveryStatus status;

    /**
     * 已尝试投递次数
     */
    @ApiModelProperty("已尝试投递次数")
    @TableField("attempt_count")
    private Integer attemptCount;

    /**
     * 最近一次响应 HTTP 状态码
     */
    @TableField("http_status")
    @ApiModelProperty("最近一次响应 HTTP 状态码")
    private Integer httpStatus;

    /**
     * 最近一次请求耗时(ms)
     */
    @TableField("duration_ms")
    @ApiModelProperty("最近一次请求耗时(ms)")
    private Integer durationMs;

    /**
     * 最近一次响应正文摘要（截断）
     */
    @TableField("response_snippet")
    @ApiModelProperty("最近一次响应正文摘要（截断）")
    private String responseSnippet;

    /**
     * 最近一次失败或跳过原因
     */
    @TableField("last_error")
    @ApiModelProperty("最近一次失败或跳过原因")
    private String lastError;

    /**
     * 下次重试时间
     */
    @ApiModelProperty("下次重试时间")
    @TableField("next_retry_at")
    private LocalDateTime nextRetryAt;

    /**
     * 投递成功时间
     */
    @ApiModelProperty("投递成功时间")
    @TableField("delivered_at")
    private LocalDateTime deliveredAt;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
