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
 * 项目任务节点表
 * </p>
 *
 * @author longlian
 * @since 2026-04-19
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("item_task_node")
public class ItemTaskNode implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 项目任务节点ID
     */
    @TableId("id")
    private Long id;

    /**
     * 所属项目任务流ID
     */
    @TableField("item_task_flow_id")
    private Long itemTaskFlowId;

    /**
     * 所属项目ID
     */
    @TableField("item_id")
    private Long itemId;

    /**
     * 所属企划ID
     */
    @TableField("project_id")
    private Long projectId;

    /**
     * 关联原子任务ID
     */
    @TableField("base_task_id")
    private Long baseTaskId;

    /**
     * 任务名称
     */
    @TableField("name")
    private String name;

    /**
     * 节点元数据字段定义快照(JSON数组)
     */
    @TableField("meta_schema")
    private String metaSchema;

    /**
     * 步骤顺序
     */
    @TableField("sort")
    private Integer sort;

    /**
     * 并行组号排序
     */
    @TableField("parallel_sort")
    private Integer parallelSort;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;

    @TableField("deleted_at")
    private LocalDateTime deletedAt;
}
