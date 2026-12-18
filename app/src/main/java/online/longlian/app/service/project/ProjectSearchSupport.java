package online.longlian.app.service.project;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.houbb.opencc4j.util.ZhConverterUtil;
import online.longlian.app.pojo.bo.project.ProjectListParamsBO;
import online.longlian.app.pojo.bo.project.ProjectSearchParamsBO;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class ProjectSearchSupport {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {
    };

    private ProjectSearchSupport() {
    }

    public static ProjectSearchParamsBO buildParams(ProjectListParamsBO params, Long typeId) {
        String keyword = params.getKeyword().trim();
        return ProjectSearchParamsBO.builder()
                .orgId(params.getOrgId())
                .typeId(typeId)
                .keyword(keyword)
                .matchPatterns(buildMatchPatterns(keyword))
                .tagMatchPattern(escapePattern(keyword))
                .sortByTime(params.getSortByTime())
                .orderDir(params.getOrderDir())
                .build();
    }

    public static List<String> keywordVariants(String keyword) {
        Set<String> keywords = new LinkedHashSet<>();
        keywords.add(keyword);
        keywords.add(ZhConverterUtil.toSimple(keyword));
        keywords.add(ZhConverterUtil.toTraditional(keyword));
        return List.copyOf(keywords);
    }

    public static String escapeLike(String text) {
        return escapePattern(text);
    }

    private static List<String> buildMatchPatterns(String keyword) {
        return keywordVariants(keyword).stream().map(text -> "%" + escapePattern(text) + "%").toList();
    }

    private static String escapePattern(String text) {
        return text.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    public static String prioritizeMetadata(String metadata, String matchedPaths) {
        if (metadata == null || matchedPaths == null || matchedPaths.isBlank()) {
            return metadata;
        }
        try {
            List<String> paths = OBJECT_MAPPER.readValue(matchedPaths, STRING_LIST_TYPE);
            if (paths == null || paths.isEmpty()) {
                return metadata;
            }
            JsonNode root = OBJECT_MAPPER.readTree(metadata);
            if (!(root instanceof ObjectNode object) || !(object.get("tags") instanceof ArrayNode tags)) {
                return metadata;
            }
            Set<String> matched = new LinkedHashSet<>(paths);
            ArrayNode ordered = OBJECT_MAPPER.createArrayNode();
            for (int i = 0; i < tags.size(); i++) {
                if (matchesTag(matched, i)) {
                    ordered.add(tags.get(i));
                }
            }
            for (int i = 0; i < tags.size(); i++) {
                if (!matchesTag(matched, i)) {
                    ordered.add(tags.get(i));
                }
            }
            object.set("tags", ordered);
            return OBJECT_MAPPER.writeValueAsString(object);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("企划搜索元数据解析失败", exception);
        }
    }

    private static boolean matchesTag(Set<String> matched, int index) {
        String path = "$.tags[" + index + "].";
        return matched.contains(path + "key") || matched.contains(path + "value");
    }
}
