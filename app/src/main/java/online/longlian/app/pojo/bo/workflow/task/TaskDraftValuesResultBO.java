package online.longlian.app.pojo.bo.workflow.task;

import java.util.Map;

/**
 * 当前接取人的暂存提交内容。
 */
public record TaskDraftValuesResultBO(
        Map<String, Object> values,
        String handoverNote
) {
}
