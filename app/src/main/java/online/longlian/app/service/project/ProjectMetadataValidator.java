package online.longlian.app.service.project;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;

import java.util.Set;

final class ProjectMetadataValidator {

    private static final Set<String> TAG_COLORS = Set.of("blue", "green", "amber", "rose", "violet");
    private static final ObjectMapper OBJECT_MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    private ProjectMetadataValidator() {
    }

    static void validate(String metadata) {
        JsonNode parsed;
        try {
            parsed = OBJECT_MAPPER.readTree(metadata);
        } catch (JacksonException exception) {
            throw new AppException(ResultCode.PARAM_ERROR, "metadata 必须是合法 JSON");
        }
        if (parsed == null || !parsed.isObject()) {
            throw new AppException(ResultCode.PARAM_ERROR, "metadata 必须是对象");
        }
        JsonNode tags = parsed.get("tags");
        if (tags == null || !tags.isArray()) {
            throw new AppException(ResultCode.PARAM_ERROR, "metadata.tags 必须是数组");
        }
        for (int i = 0; i < tags.size(); i++) {
            String path = "metadata.tags[" + i + "]";
            JsonNode tag = tags.get(i);
            if (!tag.isObject()) {
                throw new AppException(ResultCode.PARAM_ERROR, path + " 必须是对象");
            }
            validateTag(tag, path);
        }
        validateFields(parsed);
    }

    private static void validateFields(JsonNode object) {
        if (!object.has("fields")) {
            return;
        }
        JsonNode fields = object.get("fields");
        if (!fields.isArray()) {
            throw new AppException(ResultCode.PARAM_ERROR, "metadata.fields 必须是数组");
        }
        for (int i = 0; i < fields.size(); i++) {
            String path = "metadata.fields[" + i + "]";
            JsonNode field = fields.get(i);
            if (!field.isObject()) {
                throw new AppException(ResultCode.PARAM_ERROR, path + " 必须是对象");
            }
            validateField(field, path);
        }
    }

    private static void validateField(JsonNode field, String path) {
        JsonNode nameNode = field.get("name");
        if (nameNode == null || !nameNode.isTextual() || nameNode.asText().isBlank()) {
            throw new AppException(ResultCode.PARAM_ERROR, path + ".name 必须是非空白字符串");
        }
        JsonNode valueNode = field.get("value");
        if (valueNode == null || !valueNode.isTextual()) {
            throw new AppException(ResultCode.PARAM_ERROR, path + ".value 必须是字符串");
        }
        if (field.size() != 2) {
            throw new AppException(ResultCode.PARAM_ERROR, path + " 只能包含 name 和 value");
        }
    }

    private static void validateTag(JsonNode tag, String path) {
        JsonNode keyNode = tag.get("key");
        if (keyNode == null || !keyNode.isTextual() || keyNode.asText().isBlank()) {
            throw new AppException(ResultCode.PARAM_ERROR, path + ".key 必须是非空白字符串");
        }
        if (tag.has("value") && !tag.get("value").isTextual()) {
            throw new AppException(ResultCode.PARAM_ERROR, path + ".value 必须是字符串");
        }
        validateColor(tag, path);
        int allowedFieldCount = 1 + (tag.has("value") ? 1 : 0)
                + (tag.has("color") ? 1 : 0);
        if (tag.size() != allowedFieldCount) {
            throw new AppException(ResultCode.PARAM_ERROR, path + " 只能包含 key、value 和 color");
        }
    }

    private static void validateColor(JsonNode tag, String path) {
        if (!tag.has("color")) {
            return;
        }
        JsonNode colorNode = tag.get("color");
        if (!colorNode.isTextual()
                || colorNode.asText().length() > 6 || !TAG_COLORS.contains(colorNode.asText())) {
            throw new AppException(ResultCode.PARAM_ERROR,
                    path + ".color 必须是 blue、green、amber、rose 或 violet");
        }
    }
}
