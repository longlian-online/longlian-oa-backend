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
@ApiModel(value = "DomainEvent对象", description = "领域事件表（不可变事件流水）")
public class DomainEvent implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 事件ID（对外映射为 evt_<id>）
     */
    @TableId("id")
    @ApiModelProperty("事件ID（对外映射为 evt_<id>）")
    private Long id;

    /**
     * 所属组织ID
     */
    @TableField("org_id")
    @ApiModelProperty("所属组织ID")
    private Long orgId;

    /**
     * 事件类型，如 task.submitted
     */
    @TableField("event_type")
    @ApiModelProperty("事件类型，如 task.submitted")
    private String eventType;

    /**
     * 触发人ID（系统自动触发时为空）
     */
    @TableField("actor_id")
    @ApiModelProperty("触发人ID（系统自动触发时为空）")
    private Long actorId;

    /**
     * 触发人昵称快照
     */
    @ApiModelProperty("触发人昵称快照")
    @TableField("actor_nickname")
    private String actorNickname;

    /**
     * 主资源类型，如 task_instance / item / project
     */
    @TableField("resource_type")
    @ApiModelProperty("主资源类型，如 task_instance / item / project")
    private String resourceType;

    /**
     * 主资源ID
     */
    @ApiModelProperty("主资源ID")
    @TableField("resource_id")
    private Long resourceId;

    /**
     * 事件 data 快照（JSON对象）
     */
    @TableField("payload")
    @ApiModelProperty("事件 data 快照（JSON对象）")
    private String payload;

    /**
     * 事件发生时间
     */
    @TableField("occurred_at")
    @ApiModelProperty("事件发生时间")
    private LocalDateTime occurredAt;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
