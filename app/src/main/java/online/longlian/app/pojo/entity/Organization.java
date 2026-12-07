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
 * 组织表
 * </p>
 *
 * @author longlian
 * @since 2026-04-19
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("organization")
public class Organization implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 组织ID
     */
    @TableId("id")
    private Long id;

    /**
     * 组织名称
     */
    @TableField("name")
    private String name;

    /**
     * 组织头像
     */
    @TableField("avatar_file_id")
    private Long avatarFileId;

    /**
     * 组织简介
     */
    @TableField("description")
    private String description;

    /**
     * 是否在广场展示站点导航 1-开启 0-关闭
     */
    @TableField("site_navigation_enabled")
    private Boolean siteNavigationEnabled;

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
