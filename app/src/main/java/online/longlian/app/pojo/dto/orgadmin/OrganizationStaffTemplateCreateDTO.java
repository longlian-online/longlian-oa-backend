package online.longlian.app.pojo.dto.orgadmin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
@Schema(description = "创建组织 Staff 名单模板请求参数")
public class OrganizationStaffTemplateCreateDTO {

    @NotBlank(message = "模板名称不能为空")
    @Size(max = 50, message = "模板名称不能超过 50 个字符")
    @Schema(description = "模板名称", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;

    @Size(max = 200, message = "模板描述不能超过 200 个字符")
    @Schema(description = "模板描述")
    private String description;

    @Size(max = 32, message = "分组模式不能超过 32 个字符")
    @Schema(description = "分组模式：BY_TASK_NAME / BY_STAGE / BY_MEMBER，默认 BY_TASK_NAME")
    private String groupMode;

    @Size(max = 32, message = "署名来源不能超过 32 个字符")
    @Schema(description = "署名来源：STAFF_NAME_FALLBACK_NICKNAME / NICKNAME_ONLY，默认 STAFF_NAME_FALLBACK_NICKNAME")
    private String nameSource;

    @Size(max = 32, message = "纳入范围不能超过 32 个字符")
    @Schema(description = "纳入范围：ALL_CLAIMED / COMPLETED_ONLY，默认 ALL_CLAIMED")
    private String includeScope;

    @Size(max = 1000, message = "头部模板不能超过 1000 个字符")
    @Schema(description = "头部模板")
    private String headerTemplate;

    @NotBlank(message = "条目模板不能为空")
    @Size(max = 500, message = "条目模板不能超过 500 个字符")
    @Schema(description = "条目模板", requiredMode = Schema.RequiredMode.REQUIRED)
    private String itemTemplate;

    @Size(max = 1000, message = "尾部模板不能超过 1000 个字符")
    @Schema(description = "尾部模板")
    private String footerTemplate;

    @Size(max = 32, message = "成员分隔符不能超过 32 个字符")
    @Schema(description = "成员分隔符，默认 \"、\"")
    private String memberSeparator;

    @Size(max = 32, message = "条目分隔符不能超过 32 个字符")
    @Schema(description = "条目分隔符，默认 \"\\n\\n\"")
    private String itemSeparator;

    @Schema(description = "是否设为默认模板")
    private Boolean isDefault;

    @Schema(description = "排序优先级，越大越靠前，默认 0")
    private Integer priority;
}
