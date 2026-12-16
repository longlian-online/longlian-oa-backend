package online.longlian.app.service.project;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class ProjectCustomFieldRequirements {

    private static final ObjectMapper OBJECT_MAPPER = JsonMapper.builder().build();

    private ProjectCustomFieldRequirements() {
    }

    static void requireSatisfied(String metadata, List<String> requiredNames) {
        if (requiredNames.isEmpty()) {
            return;
        }
        Set<String> filled = filledNames(metadata);
        List<String> missing = new ArrayList<>();
        for (String name : requiredNames) {
            if (!filled.contains(name) && !missing.contains(name)) {
                missing.add(name);
            }
        }
        if (!missing.isEmpty()) {
            throw new AppException(ResultCode.PARAM_ERROR, "请填写必填字段：" + String.join("、", missing));
        }
    }

    private static Set<String> filledNames(String metadata) {
        JsonNode fields = parseFieldsArray(metadata);
        if (fields == null) {
            return Set.of();
        }
        Set<String> names = new HashSet<>();
        for (JsonNode field : fields) {
            String name = extractFilledFieldName(field);
            if (name != null) {
                names.add(name);
            }
        }
        return names;
    }

    private static JsonNode parseFieldsArray(String metadata) {
        if (metadata == null || metadata.isBlank()) {
            return null;
        }
        JsonNode root;
        try {
            root = OBJECT_MAPPER.readTree(metadata);
        } catch (JacksonException exception) {
            return null;
        }
        if (root == null || !root.isObject()) {
            return null;
        }
        JsonNode fields = root.get("fields");
        return fields != null && fields.isArray() ? fields : null;
    }

    private static String extractFilledFieldName(JsonNode field) {
        if (!field.isObject()) {
            return null;
        }
        JsonNode nameNode = field.get("name");
        JsonNode valueNode = field.get("value");
        if (nameNode == null || !nameNode.isTextual() || valueNode == null || !valueNode.isTextual()) {
            return null;
        }
        return valueNode.asText().isBlank() ? null : nameNode.asText().trim();
    }
}
