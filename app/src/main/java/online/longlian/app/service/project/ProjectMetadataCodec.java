package online.longlian.app.service.project;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.pojo.bo.project.ProjectCustomFieldBO;
import online.longlian.app.pojo.bo.project.ProjectTagBO;

import java.util.ArrayList;
import java.util.List;

/**
 * 企划 metadata（JSON 字符串）与结构化标签 / 自定义字段之间的双向转换及局部合并工具。
 */
public final class ProjectMetadataCodec {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    public record ParsedMetadata(List<ProjectTagBO> tags, List<ProjectCustomFieldBO> customFields) {
    }

    private ProjectMetadataCodec() {
    }

    public static ParsedMetadata parse(String metadata) {
        if (metadata == null || metadata.isBlank()) {
            return new ParsedMetadata(List.of(), List.of());
        }
        JsonNode root;
        try {
            root = OBJECT_MAPPER.readTree(metadata);
        } catch (JsonProcessingException ignored) {
            return new ParsedMetadata(List.of(), List.of());
        }
        if (root == null || !root.isObject()) {
            return new ParsedMetadata(List.of(), List.of());
        }
        return new ParsedMetadata(parseTags(root.get("tags")), parseFields(root.get("fields")));
    }

    public static String encode(List<ProjectTagBO> tags, List<ProjectCustomFieldBO> customFields) {
        ObjectNode root = OBJECT_MAPPER.createObjectNode();
        appendTags(root.putArray("tags"), tags);
        appendCustomFields(root, customFields);
        return root.toString();
    }

    private static void appendTags(ArrayNode tagsNode, List<ProjectTagBO> tags) {
        if (tags == null) {
            return;
        }
        for (ProjectTagBO tag : tags) {
            appendTag(tagsNode, tag);
        }
    }

    private static void appendTag(ArrayNode tagsNode, ProjectTagBO tag) {
        if (tag == null) {
            throw new AppException(ResultCode.PARAM_ERROR, "标签项不能为空");
        }
        ObjectNode tagNode = tagsNode.addObject();
        tagNode.put("key", tag.key() == null ? "" : tag.key());
        if (tag.value() != null) {
            tagNode.put("value", tag.value());
        }
        if (tag.color() != null && !tag.color().isBlank()) {
            tagNode.put("color", tag.color());
        }
    }

    private static void appendCustomFields(ObjectNode root, List<ProjectCustomFieldBO> customFields) {
        if (customFields == null || customFields.isEmpty()) {
            return;
        }
        ArrayNode fieldsNode = root.putArray("fields");
        for (ProjectCustomFieldBO field : customFields) {
            appendCustomField(fieldsNode, field);
        }
    }

    private static void appendCustomField(ArrayNode fieldsNode, ProjectCustomFieldBO field) {
        if (field == null) {
            throw new AppException(ResultCode.PARAM_ERROR, "自定义字段项不能为空");
        }
        ObjectNode fieldNode = fieldsNode.addObject();
        fieldNode.put("name", field.name() == null ? "" : field.name());
        fieldNode.put("value", field.value() == null ? "" : field.value());
    }

    public static String merge(String existingMetadata,
                               List<ProjectTagBO> patchTags,
                               List<ProjectCustomFieldBO> patchCustomFields) {
        if (patchTags == null && patchCustomFields == null) {
            return existingMetadata == null || existingMetadata.isBlank() ? "{\"tags\":[]}" : existingMetadata;
        }
        ParsedMetadata existing = parse(existingMetadata);
        List<ProjectTagBO> nextTags = patchTags != null ? patchTags : existing.tags();
        List<ProjectCustomFieldBO> nextFields = patchCustomFields != null ? patchCustomFields : existing.customFields();
        return encode(nextTags, nextFields);
    }

    private static List<ProjectTagBO> parseTags(JsonNode tagsNode) {
        if (tagsNode == null || !tagsNode.isArray()) {
            return List.of();
        }
        List<ProjectTagBO> result = new ArrayList<>(tagsNode.size());
        for (JsonNode item : tagsNode) {
            if (!item.isObject()) {
                continue;
            }
            JsonNode keyNode = item.get("key");
            if (keyNode == null || !keyNode.isTextual()) {
                continue;
            }
            JsonNode valueNode = item.get("value");
            JsonNode colorNode = item.get("color");
            result.add(new ProjectTagBO(
                    keyNode.asText(),
                    valueNode != null && valueNode.isTextual() ? valueNode.asText() : null,
                    colorNode != null && colorNode.isTextual() ? colorNode.asText() : null));
        }
        return List.copyOf(result);
    }

    private static List<ProjectCustomFieldBO> parseFields(JsonNode fieldsNode) {
        if (fieldsNode == null || !fieldsNode.isArray()) {
            return List.of();
        }
        List<ProjectCustomFieldBO> result = new ArrayList<>(fieldsNode.size());
        for (JsonNode item : fieldsNode) {
            if (!item.isObject()) {
                continue;
            }
            JsonNode nameNode = item.get("name");
            JsonNode valueNode = item.get("value");
            if (nameNode == null || !nameNode.isTextual()) {
                continue;
            }
            result.add(new ProjectCustomFieldBO(
                    nameNode.asText(),
                    valueNode != null && valueNode.isTextual() ? valueNode.asText() : ""));
        }
        return List.copyOf(result);
    }
}
