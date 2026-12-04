package online.longlian.app.common.enumeration;

import io.swagger.v3.oas.annotations.media.Schema;

public enum SortByTime {

    @Schema(description = "按创建时间排序")
    CREATE,

    @Schema(description = "按最近有新项目排序")
    UPDATE,

    @Schema(description = "按最近提交任务排序")
    RECENT_SUBMISSION;
}
