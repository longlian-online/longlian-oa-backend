package online.longlian.app.pojo.vo.orgadmin;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "协作概况筛选项")
public class OrgOverviewOptionVO {

    @JsonLongIdString
    @Schema(type = "string", description = "选项ID")
    private Long id;

    @Schema(description = "选项名称")
    private String name;
}
