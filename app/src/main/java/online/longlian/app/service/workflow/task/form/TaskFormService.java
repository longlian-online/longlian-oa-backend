package online.longlian.app.service.workflow.task.form;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.pojo.bo.common.TaskFormValuesResultBO;
import online.longlian.app.pojo.bo.common.TaskFormFieldBO;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** The task HTTP boundary and stored snapshots share one strict form contract. */
@Component
public class TaskFormService {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final TypeReference<Map<String, Object>> VALUES_MAP_TYPE = new TypeReference<>() {
    };
    private static final Set<String> TYPES = Set.of("text", "textarea", "file", "number", "select");
    private static final Set<String> FIELD_KEYS = Set.of("key", "label", "type", "required", "options");
    private static final Pattern FILE_ID = Pattern.compile("[1-9][0-9]*");
    /** Caps rendered digits so exponent notation cannot expand into an unbounded stored value. */
    private static final int MAX_INTEGER_DIGITS = 18;
    private static final int MAX_DECIMAL_DIGITS = 12;
    private static final int MAX_PRECISION = 24;
    private static final int MAX_NUMBER_TEXT_LENGTH = 64;

    /** Validates unique field keys and the supported form controls before taking a snapshot. */
    public List<TaskFormFieldBO> validateFields(List<TaskFormFieldBO> fields) {
        Set<String> keys = new HashSet<>();
        for (TaskFormFieldBO field : fields) {
            validateField(field);
            if (!keys.add(field.key())) {
                throw invalid("提交字段定义无效");
            }
        }
        return fields;
    }

    private void validateField(TaskFormFieldBO field) {
        if (field == null) {
            throw invalid("提交字段定义无效");
        }
        requireFieldText(field.key());
        requireFieldText(field.label());
        if (field.type() == null || !TYPES.contains(field.type())
                || field.required() == null || field.options() == null) {
            throw invalid("提交字段定义无效");
        }
        validateOptions(field);
    }

    private void requireFieldText(String text) {
        if (text == null || text.isBlank()) {
            throw invalid("提交字段定义无效");
        }
    }

    private void validateOptions(TaskFormFieldBO field) {
        Set<String> options = new HashSet<>();
        for (String option : field.options()) {
            if (option == null || option.isBlank() || !options.add(option)) {
                throw invalid("选项定义无效");
            }
        }
        if (field.type().equals("select")) {
            if (options.isEmpty()) {
                throw invalid("选项仅用于选择字段且不能为空");
            }
        } else if (!options.isEmpty()) {
            throw invalid("选项仅用于选择字段且不能为空");
        }
    }

    /** Stores validated input definitions without exposing the storage encoding to API callers. */
    public String serializeFields(List<TaskFormFieldBO> fields) {
        try {
            return OBJECT_MAPPER.writeValueAsString(validateFields(fields));
        } catch (JsonProcessingException exception) { // skipcq: TCV-001 TaskFormFieldBO 仅含校验后的标量与字符串列表
            throw new IllegalStateException("提交字段定义序列化失败", exception); // skipcq: TCV-001
        }
    }

    /** Decodes a current-format snapshot, rejecting corruption rather than returning display fallback data. */
    public List<TaskFormFieldBO> parseFields(String stored) {
        if (stored == null || stored.isBlank()) {
            throw invalid("提交字段存储无效");
        }
        try {
            JsonNode parsed = OBJECT_MAPPER.readTree(stored);
            if (parsed == null || !parsed.isArray()) {
                throw invalid("提交字段存储无效");
            }
            List<TaskFormFieldBO> fields = new ArrayList<>(parsed.size());
            for (JsonNode entry : parsed) {
                fields.add(parseFieldEntry(entry));
            }
            return validateFields(fields);
        } catch (AppException exception) {
            throw exception;
        } catch (JsonProcessingException | RuntimeException exception) {
            throw invalid("提交字段存储无效");
        }
    }

    private TaskFormFieldBO parseFieldEntry(JsonNode entry) {
        if (!entry.isObject() || !fieldNames(entry).equals(FIELD_KEYS)) {
            throw invalid("提交字段存储无效");
        }
        String key = requireTextField(entry, "key");
        String label = requireTextField(entry, "label");
        String type = requireTextField(entry, "type");
        JsonNode required = entry.get("required");
        if (!required.isBoolean()) {
            throw invalid("提交字段存储无效");
        }
        List<String> options = parseFieldOptions(entry.get("options"));
        return new TaskFormFieldBO(key, label, type, required.booleanValue(), options);
    }

    private String requireTextField(JsonNode entry, String fieldName) {
        JsonNode value = entry.get(fieldName);
        if (!value.isTextual()) {
            throw invalid("提交字段存储无效");
        }
        return value.asText();
    }

    private List<String> parseFieldOptions(JsonNode options) {
        if (!options.isArray()) {
            throw invalid("提交字段存储无效");
        }
        List<String> strings = new ArrayList<>(options.size());
        for (JsonNode option : options) {
            if (!option.isTextual()) {
                throw invalid("选项定义无效");
            }
            strings.add(option.asText());
        }
        return strings;
    }

    private static Set<String> fieldNames(JsonNode node) {
        Set<String> names = new HashSet<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    /** Checks submitted values against the server-owned definition and collects authorized file candidates. */
    public TaskFormValuesResultBO validateValues(List<TaskFormFieldBO> fields, Map<String, Object> values) {
        Set<String> keys = new HashSet<>();
        fields.forEach(field -> keys.add(field.key()));
        if (!keys.containsAll(values.keySet())) {
            throw invalid("提交包含未定义字段");
        }
        Map<String, Object> normalized = new LinkedHashMap<>();
        List<Long> resourceIds = new ArrayList<>();
        for (TaskFormFieldBO field : fields) {
            normalized.put(field.key(), normalizeValue(field, values.get(field.key()), resourceIds, true));
        }
        return new TaskFormValuesResultBO(normalized, resourceIds.stream().distinct().toList());
    }

    /** 暂存允许缺少必填项，已填写的字段仍按正式提交的类型校验。 */
    public TaskFormValuesResultBO validateDraftValues(List<TaskFormFieldBO> fields, Map<String, Object> values) {
        Set<String> keys = new HashSet<>();
        fields.forEach(field -> keys.add(field.key()));
        if (values != null && !keys.containsAll(values.keySet())) {
            throw invalid("提交包含未定义字段");
        }
        Map<String, Object> normalized = new LinkedHashMap<>();
        List<Long> resourceIds = new ArrayList<>();
        Map<String, Object> source = values == null ? Map.of() : values;
        for (TaskFormFieldBO field : fields) {
            normalized.put(field.key(), normalizeValue(field, source.get(field.key()), resourceIds, false));
        }
        return new TaskFormValuesResultBO(normalized, resourceIds.stream().distinct().toList());
    }

    private Object normalizeValue(TaskFormFieldBO field, Object value, List<Long> resourceIds, boolean required) {
        boolean empty = value == null || value instanceof String text && text.isEmpty();
        if (empty) {
            if (required && field.required()) {
                throw invalid(field.label() + "不能为空");
            }
            return null;
        }
        return field.type().equals("file")
                ? normalizeFile(field, value, resourceIds) : normalizeText(field, value, required);
    }

    private Map<String, String> normalizeFile(TaskFormFieldBO field, Object value, List<Long> resourceIds) {
        if (!(value instanceof Map<?, ?> file) || file.size() != 1
                || !(file.get("fileId") instanceof String fileId)) {
            throw invalid(field.label() + "必须为文件引用");
        }
        long id = parseFileId(fileId);
        resourceIds.add(id);
        return Map.of("fileId", Long.toString(id));
    }

    private String normalizeText(TaskFormFieldBO field, Object value, boolean required) {
        if (!(value instanceof String text)) {
            throw invalid(field.label() + "必须为文本");
        }
        if (required && field.required() && text.isBlank()) {
            throw invalid(field.label() + "不能为空");
        }
        if (field.type().equals("select") && !field.options().contains(text)) {
            throw invalid(field.label() + "选项无效");
        }
        return field.type().equals("number") ? normalizeNumber(field, text) : text;
    }

    private String normalizeNumber(TaskFormFieldBO field, String text) {
        if (text.length() > MAX_NUMBER_TEXT_LENGTH) {
            throw invalid(field.label() + "必须为有限数字");
        }
        try {
            BigDecimal number = new BigDecimal(text).stripTrailingZeros();
            long integerDigits = (long) number.precision() - (long) number.scale();
            if (number.precision() > MAX_PRECISION
                    || integerDigits > MAX_INTEGER_DIGITS
                    || number.scale() > MAX_DECIMAL_DIGITS
                    || number.scale() < -MAX_INTEGER_DIGITS) {
                throw new NumberFormatException();
            }
            return number.toPlainString();
        } catch (NumberFormatException exception) {
            throw invalid(field.label() + "必须为有限数字");
        }
    }

    /** 回读暂存。必填项可以空着，已填写的内容仍按字段类型校验。 */
    public TaskFormValuesResultBO parseDraftValues(List<TaskFormFieldBO> fields, String stored) {
        return validateDraftValues(fields, parseStoredValues(stored));
    }

    /** Revalidates persisted submission values against the task's immutable field snapshot. */
    public TaskFormValuesResultBO parseValues(List<TaskFormFieldBO> fields, String stored) {
        return validateValues(fields, parseStoredValues(stored));
    }

    private Map<String, Object> parseStoredValues(String stored) {
        if (stored == null || stored.isBlank()) {
            throw invalid("提交内容存储无效");
        }
        try {
            JsonNode parsed = OBJECT_MAPPER.readTree(stored);
            if (parsed == null || !parsed.isObject()) {
                throw invalid("提交内容存储无效");
            }
            return OBJECT_MAPPER.convertValue(parsed, VALUES_MAP_TYPE);
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            throw invalid("提交内容存储无效");
        }
    }

    /** Converts a positive decimal string ID without passing through floating-point representation. */
    public long parseFileId(String fileId) {
        try {
            if (!FILE_ID.matcher(fileId).matches()) {
                throw new NumberFormatException();
            }
            return Long.parseLong(fileId);
        } catch (NumberFormatException exception) {
            throw invalid("文件ID无效");
        }
    }

    private AppException invalid(String message) {
        return new AppException(ResultCode.PARAM_ERROR, message);
    }

}
