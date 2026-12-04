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
 * 组织自定义 Staff 名单模板表
 * </p>
 *
 * @author longlian
 * @since 
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("organization_staff_template")
public class OrganizationStaffTemplate implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * Staff 名单模板ID
     */
    @TableId("id")
    private Long id;

    /**
     * 所属组织ID
     */
    @TableField("org_id")
    private Long orgId;

    /**
     * 模板名称
     */
    @TableField("name")
    private String name;

    /**
     * 模板描述
     */
    @TableField("description")
    private String description;

    /**
     * 分组模式：BY_TASK_NAME/BY_STAGE/BY_MEMBER
     */
    @TableField("group_mode")
    private String groupMode;

    /**
     * 署名来源：STAFF_NAME_FALLBACK_NICKNAME/NICKNAME_ONLY
     */
    @TableField("name_source")
    private String nameSource;

    /**
     * 纳入范围：ALL_CLAIMED/COMPLETED_ONLY
     */
    @TableField("include_scope")
    private String includeScope;

    /**
     * 头部模板
     */
    @TableField("header_template")
    private String headerTemplate;

    /**
     * 条目模板
     */
    @TableField("item_template")
    private String itemTemplate;

    /**
     * 尾部模板
     */
    @TableField("footer_template")
    private String footerTemplate;

    /**
     * 成员分隔符
     */
    @TableField("member_separator")
    private String memberSeparator;

    /**
     * 条目分隔符
     */
    @TableField("item_separator")
    private String itemSeparator;

    /**
     * 是否默认模板：1-是，0-否
     */
    @TableField("is_default")
    private Byte isDefault;

    /**
     * 排序优先级，越大越靠前
     */
    @TableField("priority")
    private Integer priority;

    /**
     * 创建人ID
     */
    @TableField("creator_id")
    private Long creatorId;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;

    @TableField("deleted_at")
    private LocalDateTime deletedAt;
}
