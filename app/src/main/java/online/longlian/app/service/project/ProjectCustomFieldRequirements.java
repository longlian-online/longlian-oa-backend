package online.longlian.app.service.project;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class ProjectCustomFieldRequirements {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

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
        if (metadata == null || metadata.isBlank()) {
            return Set.of();
        }
        JsonNode root;
        try {
            root = OBJECT_MAPPER.readTree(metadata);
        } catch (JsonProcessingException exception) {
            return Set.of();
        }
        if (root == null || !root.isObject()) {
            return Set.of();
        }
        JsonNode fields = root.get("fields");
        if (fields == null || !fields.isArray()) {
            return Set.of();
        }
        Set<String> names = new HashSet<>();
        for (JsonNode field : fields) {
            if (!field.isObject()) {
                continue;
            }
            JsonNode nameNode = field.get("name");
            JsonNode valueNode = field.get("value");
            if (nameNode == null || !nameNode.isTextual() || valueNode == null || !valueNode.isTextual()) {
                continue;
            }
            if (!valueNode.asText().isBlank()) {
                names.add(nameNode.asText().trim());
            }
        }
        return names;
    }
}
