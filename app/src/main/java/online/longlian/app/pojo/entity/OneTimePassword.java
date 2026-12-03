package online.longlian.app.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.OTPStatus;
import online.longlian.common.enumeration.OTPType;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * <p>
 * 一次性密码（otp）表
 * </p>
 *
 * @author longlian
 * @since 
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("one_time_password")
public class OneTimePassword implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId("id")
    private Long id;

    /**
     * 验证码
     */
    @TableField("code")
    private String code;

    /**
     * 过期时间，为空表示不过期
     */
    @TableField("expired_at")
    private LocalDateTime expiredAt;

    /**
     * 使用时间
     */
    @TableField("used_at")
    private LocalDateTime usedAt;

    /**
     * 使用上限，为空表示不限次数
     */
    @TableField("max_uses")
    private Integer maxUses;

    /**
     * 已使用次数
     */
    @TableField("use_count")
    private Integer useCount;

    /**
     * 业务类型 1.邀请创建组织 2.邀请加入组织
     */
    @TableField("biz_type")
    private OTPType bizType;

    /**
     * 状态 0-待使用 1-已使用
     */
    @TableField("status")
    private OTPStatus status;

    /**
     * 创建者 ID
     */
    @TableField("creator_id")
    private Long creatorId;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
