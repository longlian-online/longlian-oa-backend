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
@Schema(description = "组织站点分组项")
public class OrganizationSiteGroupVO {

    @JsonLongIdString
    @Schema(type = "string", description = "站点分组ID")
    private Long id;

    @Schema(description = "分组名称")
    private String name;

    @Schema(description = "分组排序权重，值越大越靠前")
    private Integer priority;

    @Schema(description = "该分组下的站点数量（含已停用）")
    private Long siteCount;

    @Schema(description = "创建时间")
    private LocalDateTime createdAt;

    @Schema(description = "更新时间")
    private LocalDateTime updatedAt;
}
