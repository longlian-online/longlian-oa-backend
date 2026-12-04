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
 * 组织成员表
 * </p>
 *
 * @author longlian
 * @since 
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("organization_member")
public class OrganizationMember implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId("id")
    private Long id;

    /**
     * 组织ID
     */
    @TableField("org_id")
    private Long orgId;

    /**
     * 用户ID
     */
    @TableField("user_id")
    private Long userId;

    /**
     * 组织内角色：ORG_OWNER/ORG_ADMIN/ORG_USER
     */
    @TableField("org_role")
    private String orgRole;

    /**
     * 组织内 Staff 署名（为空时名单回退系统昵称）
     */
    @TableField("staff_name")
    private String staffName;

    /**
     * 入组时间
     */
    @TableField("joined_at")
    private LocalDateTime joinedAt;

    /**
     * 上次提交任务时间
     */
    @TableField("last_submitted_at")
    private LocalDateTime lastSubmittedAt;

    /**
     * 任务提交总数
     */
    @TableField("submit_count")
    private Integer submitCount;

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
