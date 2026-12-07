package online.longlian.app.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.Status;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("organization_site")
public class OrganizationSite implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId("id")
    private Long id;

    @TableField("org_id")
    private Long orgId;

    @TableField("name")
    private String name;

    @TableField("url")
    private String url;

    @TableField("group_name")
    private String groupName;

    @TableField("icon")
    private String icon;

    @TableField("icon_file_id")
    private Long iconFileId;

    @TableField("description")
    private String description;

    @TableField("resident")
    private Boolean resident;

    @TableField("priority")
    private Integer priority;

    @TableField("status")
    private Status status;

    @TableField("creator_id")
    private Long creatorId;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;

    @TableField("deleted_at")
    private LocalDateTime deletedAt;
}
