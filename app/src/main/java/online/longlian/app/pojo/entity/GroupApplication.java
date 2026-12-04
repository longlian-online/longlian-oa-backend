package online.longlian.app.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.ApplicationStatus;
import online.longlian.common.enumeration.ApplicationType;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * <p>
 * 入组申请表
 * </p>
 *
 * @author longlian
 * @since 
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("group_application")
public class GroupApplication implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId("id")
    private Long id;

    /**
     * 目标组织ID
     */
    @TableField("org_id")
    private Long orgId;

    /**
     * 提交申请时使用的邀请码ID
     */
    @TableField("otp_id")
    private Long otpId;

    /**
     * 申请人ID（注册待审时为空）
     */
    @TableField("user_id")
    private Long userId;

    /**
     * 注册待审密码哈希，审批后清空
     */
    @TableField("password_hash")
    private String passwordHash;

    /**
     * 状态：0-待审核 1-通过 2-拒绝
     */
    @TableField("status")
    private ApplicationStatus status;

    /**
     * 审核人ID
     */
    @TableField("reviewer_id")
    private Long reviewerId;

    /**
     * 审核时间
     */
    @TableField("reviewed_at")
    private LocalDateTime reviewedAt;

    /**
     * 审核备注
     */
    @TableField("review_remark")
    private String reviewRemark;

    /**
     * 申请入组的类型：0-注册入组 1-已注册用户入组
     */
    @TableField("application_type")
    private ApplicationType applicationType;

    /**
     * 用户名
     */
    @TableField("username")
    private String username;

    /**
     * 昵称
     */
    @TableField("nickname")
    private String nickname;

    /**
     * 邮箱
     */
    @TableField("email")
    private String email;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;

    @TableField("deleted_at")
    private LocalDateTime deletedAt;
}
