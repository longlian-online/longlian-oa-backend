package online.longlian.app.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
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
 * @since 2026-04-19
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("project")
@ApiModel(value = "Project对象", description = "企划表")
public class Project implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId("id")
    private Long id;

    /**
     * 所属组织ID
     */
    @TableField("org_id")
    @ApiModelProperty("所属组织ID")
    private Long orgId;

    /**
     * 企划类型ID
     */
    @TableField("type_id")
    @ApiModelProperty("企划类型ID")
    private Long typeId;

    /**
     * 企划名称
     */
    @TableField("title")
    @ApiModelProperty("企划名称")
    private String title;

    /**
     * 别名
     */
    @TableField("alias")
    @ApiModelProperty("别名")
    private String alias;

    /**
     * 扩展信息(JSON字符串)
     */
    @TableField("metadata")
    @ApiModelProperty("扩展信息(JSON字符串)")
    private String metadata;

    /**
     * 封面图
     */
    @ApiModelProperty("封面图")
    @TableField("cover_file_id")
    private Long coverFileId;

    /**
     * 缩略图
     */
    @ApiModelProperty("缩略图")
    @TableField("thumbnail_file_id")
    private Long thumbnailFileId;

    /**
     * 简介
     */
    @ApiModelProperty("简介")
    @TableField("description")
    private String description;

    /**
     * 状态 1-进行中 2-已完成 3-已归档
     */
    @TableField("status")
    @ApiModelProperty("状态 1-进行中 2-已完成 3-已归档")
    private ProjectStatus status;

    /**
     * 资源状态 1-启用 0-禁用
     */
    @TableField("resource_status")
    @ApiModelProperty("资源状态 1-启用 0-禁用")
    private Status resourceStatus;

    /**
     * 创建人ID
     */
    @TableField("creator_id")
    @ApiModelProperty("创建人ID")
    private Long creatorId;

    /**
     * 负责人ID
     */
    @TableField("leader_id")
    @ApiModelProperty("负责人ID")
    private Long leaderId;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;

    @TableField("deleted_at")
    private LocalDateTime deletedAt;
}
