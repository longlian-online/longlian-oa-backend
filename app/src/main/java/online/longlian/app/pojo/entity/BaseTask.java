package online.longlian.app.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.Status;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * <p>
 * 原子任务表（最小任务单元）
 * </p>
 *
 * @author longlian
 * @since 
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("base_task")
public class BaseTask implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 原子任务ID
     */
    @TableId("id")
    private Long id;

    /**
     * 所属组织ID
     */
    @TableField("org_id")
    private Long orgId;

    /**
     * 任务名称（标题）（如：创建/翻译/校对）
     */
    @TableField("name")
    private String name;

    /**
     * Lucide 图标组件名
     */
    @TableField("icon")
    private String icon;

    /**
     * 主题色，空为默认。blue/green/amber/rose/violet/cyan/orange/indigo
     */
    @TableField("color")
    private String color;

    /**
     * 任务说明（简介）
     */
    @TableField("description")
    private String description;

    /**
     * 元数据字段定义(JSON数组)
     */
    @TableField("meta_schema")
    private String metaSchema;

    /**
     * 状态 1-启用 0-禁用
     */
    @TableField("status")
    private Status status;

    /**
     * 创建人ID
     */
    @TableField("creator_id")
    private Long creatorId;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;

    @TableField("deleted_at")
    private LocalDateTime deletedAt;
}
