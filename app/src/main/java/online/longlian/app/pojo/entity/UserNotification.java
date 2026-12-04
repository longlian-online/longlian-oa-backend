package online.longlian.app.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.InboxNotificationKind;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * <p>
 * 站内通知表
 * </p>
 *
 * @author longlian
 * @since 
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("user_notification")
public class UserNotification implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 通知ID
     */
    @TableId("id")
    private Long id;

    /**
     * 组织作用域
     */
    @TableField("org_id")
    private Long orgId;

    /**
     * 固定收件人ID
     */
    @TableField("recipient_user_id")
    private Long recipientUserId;

    /**
     * 类型 1-TASK_READY 2-ITEM_COMPLETED 3-TASK_ASSIGNED
     */
    @TableField("kind")
    private InboxNotificationKind kind;

    /**
     * 类型定义的来源ID
     */
    @TableField("source_id")
    private Long sourceId;

    /**
     * 类型定义的一次触发ID
     */
    @TableField("trigger_id")
    private Long triggerId;

    /**
     * 已读时间，NULL为未读
     */
    @TableField("read_at")
    private LocalDateTime readAt;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;

    @TableField("deleted_at")
    private LocalDateTime deletedAt;
}
