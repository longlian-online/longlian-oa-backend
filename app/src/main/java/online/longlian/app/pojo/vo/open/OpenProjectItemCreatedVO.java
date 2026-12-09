package online.longlian.app.pojo.vo.open;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.app.common.annotation.JsonLongIdString;

import java.util.List;

/**
 * 开放面新建项目响应（返回新建项目 ID 及已生成的任务流节点摘要）。字段冻结：只增不删。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "开放接口创建项目响应")
public class OpenProjectItemCreatedVO {

    @JsonLongIdString
    @Schema(type = "string", description = "新建项目ID")
    private Long id;

    @Schema(description = "已生成的任务流节点列表（含 taskInstanceId、submitFields、状态与 revision）")
    private List<OpenProjectItemNodeVO> nodes;
}
