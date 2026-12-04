package online.longlian.app.pojo.vo.orgadmin;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "组织 Staff 名单模板信息")
public class OrganizationStaffTemplateVO {

    @JsonLongIdString
    @Schema(type = "string", description = "模板ID")
    private Long id;

    @Schema(description = "模板名称")
    private String name;

    @Schema(description = "模板描述")
    private String description;

    @Schema(description = "分组模式：BY_TASK_NAME / BY_STAGE / BY_MEMBER")
    private String groupMode;

    @Schema(description = "署名来源：STAFF_NAME_FALLBACK_NICKNAME / NICKNAME_ONLY")
    private String nameSource;

    @Schema(description = "纳入范围：ALL_CLAIMED / COMPLETED_ONLY")
    private String includeScope;

    @Schema(description = "头部模板")
    private String headerTemplate;

    @Schema(description = "条目模板")
    private String itemTemplate;

    @Schema(description = "尾部模板")
    private String footerTemplate;

    @Schema(description = "成员分隔符")
    private String memberSeparator;

    @Schema(description = "条目分隔符")
    private String itemSeparator;

    @Schema(description = "是否默认模板")
    private Boolean isDefault;

    @Schema(description = "排序优先级，越大越靠前")
    private Integer priority;

    @Schema(description = "创建时间")
    private LocalDateTime createdAt;

    @Schema(description = "更新时间")
    private LocalDateTime updatedAt;
}
