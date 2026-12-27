package online.longlian.app.pojo.vo.app;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "企划维护者列表")
public class ProjectMaintainerListVO {

    @Schema(description = "当前启用中的企划维护者列表")
    private List<ProjectMaintainerVO> list;

    @Schema(description = "单企划维护者数量上限")
    private int maxCount;
}
