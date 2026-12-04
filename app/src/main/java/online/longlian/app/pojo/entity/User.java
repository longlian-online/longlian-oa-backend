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
 * 系统用户表
 * </p>
 *
 * @author longlian
 * @since 
 */
@Data
@Builder
@NoArgsConstructor
@TableName("user")
@AllArgsConstructor
public class User implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 用户ID
     */
    @TableId("id")
    private Long id;

    /**
     * 用户名（登录用）
     */
    @TableField("username")
    private String username;

    /**
     * 密码（加密存储）
     */
    @TableField("password")
    private String password;

    /**
     * 昵称（展示用）
     */
    @TableField("nickname")
    private String nickname;

    /**
     * 邮箱（登录/通知，未绑定时为NULL）
     */
    @TableField("email")
    private String email;

    /**
     * 用户头像
     */
    @TableField("avatar_file_id")
    private Long avatarFileId;

    /**
     * 默认组织ID
     */
    @TableField("default_org_id")
    private Long defaultOrgId;

    /**
     * 用户配置
     */
    @TableField("config")
    private String config;

    /**
     * 状态 1-启用 0-禁用
     */
    @TableField("status")
    private Status status;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;

    @TableField("deleted_at")
    private LocalDateTime deletedAt;
}
