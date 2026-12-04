package online.longlian.app.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.DeletionRequestStatus;
import online.longlian.common.enumeration.DeletionTargetType;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("deletion_request")
public class DeletionRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId("id")
    private Long id;

    @TableField("org_id")
    private Long orgId;

    @TableField("target_type")
    private DeletionTargetType targetType;

    @TableField("target_id")
    private Long targetId;

    @TableField("project_id")
    private Long projectId;

    @TableField("target_title")
    private String targetTitle;

    @TableField("reason")
    private String reason;

    @TableField("requester_id")
    private Long requesterId;

    @TableField("status")
    private DeletionRequestStatus status;

    @TableField("reviewer_id")
    private Long reviewerId;

    @TableField("reviewed_at")
    private LocalDateTime reviewedAt;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;

    @TableField("deleted_at")
    private LocalDateTime deletedAt;
}
