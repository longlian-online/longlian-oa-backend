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
 * 多因素认证凭据表
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("mfa_credential")
public class MfaCredential implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId("id")
    private Long id;

    @TableField("subject_type")
    private String subjectType;

    @TableField("subject_id")
    private Long subjectId;

    @TableField("factor_type")
    private String factorType;

    @TableField("label")
    private String label;

    @TableField("secret_ciphertext")
    private String secretCiphertext;

    @TableField("credential_key")
    private String credentialKey;

    @TableField("sign_count")
    private Long signCount;

    @TableField("last_used_at")
    private LocalDateTime lastUsedAt;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
