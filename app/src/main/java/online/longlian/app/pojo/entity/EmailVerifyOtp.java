package online.longlian.app.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.EmailVerifySendStatus;
import online.longlian.common.enumeration.EmailVerifyBusinessType;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * <p>
 * 邮箱验证码扩展表
 * </p>
 *
 * @author longlian
 * @since 
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("email_verify_otp")
public class EmailVerifyOtp implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 邮箱验证码ID
     */
    @TableId("id")
    private Long id;

    /**
     * 关联验证码ID
     */
    @TableField("otp_id")
    private Long otpId;

    /**
     * 接收者邮箱
     */
    @TableField("receiver")
    private String receiver;

    /**
     * 业务类型 0-登录 1-注册 2-忘记密码
     */
    @TableField("business_type")
    private EmailVerifyBusinessType businessType;

    /**
     * 发送状态 0-待发送 1-发送成功 2-发送失败
     */
    @TableField("send_status")
    private EmailVerifySendStatus sendStatus;

    /**
     * 发送成功时间
     */
    @TableField("sent_at")
    private LocalDateTime sentAt;

    /**
     * 发送失败时间
     */
    @TableField("failed_at")
    private LocalDateTime failedAt;

    /**
     * 发送失败原因
     */
    @TableField("fail_reason")
    private String failReason;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;

    @TableField("deleted_at")
    private LocalDateTime deletedAt;
}
