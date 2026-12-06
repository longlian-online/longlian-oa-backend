package online.longlian.app.pojo.dto.orgadmin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;
import online.longlian.app.pojo.dto.common.PageRequestDTO;

@EqualsAndHashCode(callSuper = true)
@Data
@Schema(description = "组织站点导航列表查询请求参数")
public class OrganizationSiteListDTO extends PageRequestDTO {

    @Size(max = 50, message = "搜索关键词长度不能超过 50 个字符")
    @Schema(description = "按名称、地址、分组或说明模糊搜索")
    private String keyword;

    @Override
    public boolean canEqual(final Object other) {
        return other instanceof OrganizationSiteListDTO;
    }
}
