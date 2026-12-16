package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

import java.util.List;

/**
 * 开放面流程模板选项。字段冻结：只增不删。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口流程模板选项")
public class OpenTaskTemplateOptionVO {

    @JsonLongIdString
    @Schema(type = "string", description = "模板ID")
    private Long id;

    @Schema(description = "模板名称")
    private String name;

    @Schema(description = "模板说明")
    private String description;

    @Schema(description = "模板节点列表")
    private List<OpenTaskTemplateNodeVO> nodes;

    public OpenTaskTemplateOptionVO(Long id, String name, List<OpenTaskTemplateNodeVO> nodes) {
        this(id, name, null, nodes);
    }
}
