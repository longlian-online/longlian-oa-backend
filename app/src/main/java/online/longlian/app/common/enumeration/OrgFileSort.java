package online.longlian.app.common.enumeration;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "组织文件目录浏览排序方式")
public enum OrgFileSort {

    @Schema(description = "当前层级默认顺序")
    DEFAULT,

    @Schema(description = "按名称排序（适用于类型、企划、项目、任务文件夹层级）")
    NAME,

    @Schema(description = "按创建时间排序（适用于类型、企划、项目、任务文件夹层级）")
    CREATED_AT,

    @Schema(description = "按提交时间排序（适用于项目或任务下的文件列表）")
    RECENT_SUBMISSION
}
