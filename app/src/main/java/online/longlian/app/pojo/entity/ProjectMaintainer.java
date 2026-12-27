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
 * 企划维护者关联表
 * </p>
 *
 * @author longlian
 * @since
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("project_maintainer")
public class ProjectMaintainer implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 主键ID
     */
    @TableId("id")
    private Long id;

    /**
     * 所属组织ID
     */
    @TableField("org_id")
    private Long orgId;

    /**
     * 所属企划ID
     */
    @TableField("project_id")
    private Long projectId;

    /**
     * 维护者用户ID
     */
    @TableField("user_id")
    private Long userId;

    /**
     * 任命人用户ID
     */
    @TableField("granted_by")
    private Long grantedBy;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
