package online.longlian.app.pojo.bo.workflow.plaza;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 任务广场键集分页结果：lastProjectId/lastProjectUpdatedAt 为本页最后一个企划的键，调用方据此编码下一页游标。
 */
public record TaskPlazaKeysetResultBO(List<PlazaProjectGroupResultBO> groups,
                                       Long lastProjectId, LocalDateTime lastProjectUpdatedAt, boolean hasMore) {
}
