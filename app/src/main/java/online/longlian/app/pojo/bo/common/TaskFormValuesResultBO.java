package online.longlian.app.pojo.bo.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

/** Normalized submission data and distinct resource IDs for the enclosing submission transaction. */
public record TaskFormValuesResultBO(Map<String, Object> values, List<Long> resourceIds) {
    private static final ObjectMapper OBJECT_MAPPER = JsonMapper.builder()
            .changeDefaultPropertyInclusion(ignored ->
                    JsonInclude.Value.construct(JsonInclude.Include.NON_NULL, JsonInclude.Include.NON_NULL))
            .build();

    /** Persists business values only; transient file URLs and display data are not stored. */
    public String serialize() {
        try {
            return OBJECT_MAPPER.writeValueAsString(values);
        } catch (JacksonException exception) { // skipcq: TCV-001 values 仅含校验后的标量与单层文件引用 Map
            throw new IllegalStateException("任务提交表单序列化失败", exception); // skipcq: TCV-001
        }
    }
}
