package online.longlian.app.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.ProjectStatus;
import online.longlian.common.enumeration.Status;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * <p>
 * 企划表
 * </p>
 *
 * @author longlian
 * @since 
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("project")
public class Project implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId("id")
    private Long id;

    /**
     * 所属组织ID
     */
    @TableField("org_id")
    private Long orgId;

    /**
     * 企划类型ID
     */
    @TableField("type_id")
    private Long typeId;

    /**
     * 企划名称
     */
    @TableField("title")
    private String title;

    /**
     * 别名
     */
    @TableField("alias")
    private String alias;

    /**
     * 扩展信息(JSON字符串)
     */
    @TableField("metadata")
    private String metadata;

    /**
     * 封面图
     */
    @TableField("cover_file_id")
    private Long coverFileId;

    /**
     * 缩略图
     */
    @TableField("thumbnail_file_id")
    private Long thumbnailFileId;

    /**
     * 简介
     */
    @TableField("description")
    private String description;

    /**
     * 状态 1-进行中 2-已完成 3-已归档
     */
    @TableField("status")
    private ProjectStatus status;

    /**
     * 资源状态 1-启用 0-禁用
     */
    @TableField("resource_status")
    private Status resourceStatus;

    /**
     * 创建人ID
     */
    @TableField("creator_id")
    private Long creatorId;

    /**
     * 负责人ID
     */
    @TableField("leader_id")
    private Long leaderId;

    /**
     * 默认流程模板ID
     */
    @TableField("default_task_template_id")
    private Long defaultTaskTemplateId;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;

    @TableField("deleted_at")
    private LocalDateTime deletedAt;
}
