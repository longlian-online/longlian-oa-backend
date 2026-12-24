package online.longlian.app.pojo.vo.orgadmin;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

public record OrgFileProjectVO(String projectId, String projectTitle, String typeId, String typeName,
                               @Schema(description = "当前排序对应的企划创建时间或最近提交时间，按名称排序或暂无提交时为空")
                               LocalDateTime sortTime) {
}
