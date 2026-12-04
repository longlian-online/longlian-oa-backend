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
 * 企划类型表
 * </p>
 *
 * @author longlian
 * @since 2026-04-19
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("project_type")
public class ProjectType implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 企划类型ID
     */
    @TableId("id")
    private Long id;

    /**
     * 所属组织ID
     */
    @TableField("org_id")
    private Long orgId;

    /**
     * 类型名称（如：漫画/小说/美术/视频）
     */
    @TableField("name")
    private String name;

    /**
     * 优先级，仅用户端类型列表按值降序
     */
    @TableField("priority")
    private Integer priority;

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
