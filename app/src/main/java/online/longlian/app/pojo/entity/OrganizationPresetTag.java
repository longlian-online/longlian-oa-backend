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
 * 组织预制标签表
 * </p>
 *
 * @author longlian
 * @since 2026-10-25
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("organization_preset_tag")
public class OrganizationPresetTag implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 组织预制标签ID
     */
    @TableId("id")
    private Long id;

    /**
     * 所属组织ID
     */
    @TableField("org_id")
    private Long orgId;

    /**
     * 标签名
     */
    @TableField("name")
    private String name;

    /**
     * 颜色，空为默认。blue/green/amber/rose/violet
     */
    @TableField("color")
    private String color;

    /**
     * 优先级，仅用户端下拉按值降序
     */
    @TableField("priority")
    private Integer priority;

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
