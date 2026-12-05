package online.longlian.app.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.TaskInstanceStatus;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * <p>
 * 任务实例表
 * </p>
 *
 * @author longlian
 * @since 
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("task_instance")
public class TaskInstance implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId("id")
    private Long id;

    /**
     * 所属企划ID
     */
    @TableField("project_id")
    private Long projectId;

    /**
     * 所属项目ID
     */
    @TableField("item_id")
    private Long itemId;

    /**
     * 关联项目任务节点ID
     */
    @TableField("item_task_node_id")
    private Long itemTaskNodeId;

    /**
     * 关联任务流ID
     */
    @TableField("task_flow_id")
    private Long taskFlowId;

    /**
     * 接取人ID
     */
    @TableField("assignee_id")
    private Long assigneeId;

    /**
     * 接取时间（接取写入，放弃清空，打回/重置保留）
     */
    @TableField("claimed_at")
    private LocalDateTime claimedAt;

    /**
     * 任务状态 1-PENDING(待接取) 2-CLAIMED(待提交) 3-COMPLETED(已完成)
     */
    @TableField("status")
    private TaskInstanceStatus status;

    /**
     * 任务状态修订号（每次状态写入递增，防止旧操作重放）
     */
    @TableField("revision")
    private Long revision;

    /**
     * 提交时间
     */
    @TableField("submitted_at")
    private LocalDateTime submittedAt;

    /**
     * 完成时间
     */
    @TableField("completed_at")
    private LocalDateTime completedAt;

    /** 接取人暂存的提交内容，仅本人可见；正式提交或放弃后清空。 */
    @TableField("draft_metadata")
    private String draftMetadata;

    /** 接取人暂存的交接备注，仅本人可见；正式提交或放弃后清空。 */
    @TableField("draft_handover_note")
    private String draftHandoverNote;

    @TableField("draft_updated_at")
    private LocalDateTime draftUpdatedAt;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;

    @TableField("deleted_at")
    private LocalDateTime deletedAt;
}
