package online.longlian.app.common.enumeration;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "组织文件跨类型查找企划的排序方式")
public enum ProjectLookupSort {

    @Schema(description = "按企划名称排序")
    NAME,

    @Schema(description = "按最近提交时间排序，无提交的企划排在末尾")
    RECENT_SUBMISSION,

    @Schema(description = "按企划创建时间排序")
    CREATED_AT
}
