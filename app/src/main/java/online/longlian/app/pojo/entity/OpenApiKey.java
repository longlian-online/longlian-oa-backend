package online.longlian.app.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.OpenApiKeyStatus;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * <p>
 * OpenAPI 密钥表
 * </p>
 *
 * @author longlian
 * @since 
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("open_api_key")
public class OpenApiKey implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 密钥ID
     */
    @TableId("id")
    private Long id;

    /**
     * 所属组织ID
     */
    @TableField("org_id")
    private Long orgId;

    /**
     * 所属用户ID
     */
    @TableField("user_id")
    private Long userId;

    /**
     * 密钥名称
     */
    @TableField("name")
    private String name;

    /**
     * 密钥明文的 SHA-256 十六进制，明文不落库
     */
    @TableField("key_hash")
    private String keyHash;

    /**
     * 状态 1-启用 0-吊销
     */
    @TableField("status")
    private OpenApiKeyStatus status;

    /**
     * 最近一次成功认证时间，异步更新
     */
    @TableField("last_used_at")
    private LocalDateTime lastUsedAt;

    /**
     * 吊销时间
     */
    @TableField("revoked_at")
    private LocalDateTime revokedAt;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
