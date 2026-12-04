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
 * 领域事件表（不可变事件流水）
 * </p>
 *
 * @author longlian
 * @since 
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("domain_event")
public class DomainEvent implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 事件ID（对外映射为 evt_<id>）
     */
    @TableId("id")
    private Long id;

    /**
     * 所属组织ID
     */
    @TableField("org_id")
    private Long orgId;

    /**
     * 事件类型，如 task.submitted
     */
    @TableField("event_type")
    private String eventType;

    /**
     * 触发人ID（系统自动触发时为空）
     */
    @TableField("actor_id")
    private Long actorId;

    /**
     * 触发人昵称快照
     */
    @TableField("actor_nickname")
    private String actorNickname;

    /**
     * 主资源类型，如 task_instance / item / project
     */
    @TableField("resource_type")
    private String resourceType;

    /**
     * 主资源ID
     */
    @TableField("resource_id")
    private Long resourceId;

    /**
     * 事件 data 快照（JSON对象）
     */
    @TableField("payload")
    private String payload;

    /**
     * 事件发生时间
     */
    @TableField("occurred_at")
    private LocalDateTime occurredAt;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
