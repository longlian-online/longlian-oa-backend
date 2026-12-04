package online.longlian.app.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * <p>
 * Webhook 端点订阅事件表
 * </p>
 *
 * @author longlian
 * @since 
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("webhook_endpoint_event")
public class WebhookEndpointEvent implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 订阅关系ID
     */
    @TableId("id")
    private Long id;

    /**
     * 所属组织ID
     */
    @TableField("org_id")
    private Long orgId;

    /**
     * Webhook 端点ID
     */
    @TableField("endpoint_id")
    private Long endpointId;

    /**
     * 订阅的事件类型（如 task.submitted 或 *）
     */
    @TableField("event_type")
    private String eventType;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
