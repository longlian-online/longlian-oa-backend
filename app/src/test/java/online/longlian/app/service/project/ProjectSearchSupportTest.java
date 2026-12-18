package online.longlian.app.service.project;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import online.longlian.app.common.enumeration.SortByTime;
import online.longlian.app.common.enumeration.SortDirection;
import online.longlian.app.pojo.bo.project.ProjectListParamsBO;
import online.longlian.app.pojo.bo.project.ProjectSearchParamsBO;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProjectSearchSupportTest {

    private static final ObjectMapper OBJECT_MAPPER = JsonMapper.builder().build();
    private static final TypeReference<List<Map<String, String>>> TAG_LIST_TYPE = new TypeReference<>() {
    };

    @Test
    void buildParams_preservesFiltersAndEscapesLiteralWildcards() {
        ProjectSearchParamsBO result = ProjectSearchSupport.buildParams(ProjectListParamsBO.builder()
                .orgId(7L).keyword("  50%_!  ")
                .sortByTime(SortByTime.UPDATE).orderDir(SortDirection.ASC).build(), 9L);

        assertThat(result.getOrgId()).isEqualTo(7L);
        assertThat(result.getTypeId()).isEqualTo(9L);
        assertThat(result.getKeyword()).isEqualTo("50%_!");
        assertThat(result.getMatchPatterns()).containsExactly("%50!%!_!!%");
        assertThat(result.getTagMatchPattern()).isEqualTo("50!%!_!!");
        assertThat(result.getSortByTime()).isEqualTo(SortByTime.UPDATE);
        assertThat(result.getOrderDir()).isEqualTo(SortDirection.ASC);
    }

    /** 内部空白和重复词按原样保留，不生成独立词的搜索模式。 */
    @Test
    void shouldPreserveWholeKeywordWithoutSplitting() {
        ProjectSearchParamsBO result = ProjectSearchSupport.buildParams(ProjectListParamsBO.builder()
                .keyword("  星海　银河\tGo OA 星海  ").build(), null);

        assertThat(result.getKeyword()).isEqualTo("星海　银河\tGo OA 星海");
        assertThat(result.getMatchPatterns()).contains("%星海　银河\tGo OA 星海%");
        assertThat(result.getTagMatchPattern()).isEqualTo("星海　银河\tGo OA 星海");
    }

    /** 多词关键词中的通配符按字面转义，标题别名和 tag 共用完整关键词。 */
    @Test
    void shouldEscapeLiteralWildcardsInWholeMultiwordKeyword() {
        ProjectSearchParamsBO result = ProjectSearchSupport.buildParams(ProjectListParamsBO.builder()
                .keyword("50%_! Go").build(), null);

        assertThat(result.getMatchPatterns()).containsExactly("%50!%!_!! Go%");
        assertThat(result.getTagMatchPattern()).isEqualTo("50!%!_!! Go");
    }

    /** 原文优先，简繁候选去重，元信息仍使用原始关键词。 */
    @Test
    void shouldExpandSimplifiedAndTraditionalKeywords() {
        ProjectSearchParamsBO simplified = ProjectSearchSupport.buildParams(ProjectListParamsBO.builder()
                .keyword("  结晶  ").build(), null);
        ProjectSearchParamsBO traditional = ProjectSearchSupport.buildParams(ProjectListParamsBO.builder()
                .keyword("結晶").build(), null);

        assertThat(simplified.getMatchPatterns()).containsExactly("%结晶%", "%結晶%");
        assertThat(traditional.getMatchPatterns()).containsExactly("%結晶%", "%结晶%");
        assertThat(simplified.getTagMatchPattern()).isEqualTo("结晶");
        assertThat(traditional.getTagMatchPattern()).isEqualTo("結晶");
    }

    /** 混合输入保留原文，并在转换后逐一转义通配符。 */
    @Test
    void shouldEscapeEveryExpandedPatternWithoutSplittingMixedKeyword() {
        ProjectSearchParamsBO result = ProjectSearchSupport.buildParams(ProjectListParamsBO.builder()
                .keyword("  銀色的结晶 50%_!  ").build(), null);

        assertThat(result.getMatchPatterns()).containsExactly(
                "%銀色的结晶 50!%!_!!%", "%银色的结晶 50!%!_!!%", "%銀色的結晶 50!%!_!!%");
        assertThat(result.getKeyword()).isEqualTo("銀色的结晶 50%_!");
        assertThat(result.getTagMatchPattern()).isEqualTo("銀色的结晶 50!%!_!!");
    }

    /** 命中项稳定前置，重复路径不重复输出，保留顶层额外字段。 */
    @Test
    void shouldMoveMatchingTagsStably() throws Exception {
        String result = ProjectSearchSupport.prioritizeMetadata(
                "{\"note\":\"保留\",\"tags\":[{\"key\":\"作者\",\"value\":\"山田\"},{\"key\":\"系列\",\"value\":\"星海\"},{\"key\":\"语言\",\"value\":\"中文\"},{\"key\":\"系列\",\"value\":\"星海\"}]}",
                "[\"$.tags[3].value\",\"$.tags[1].value\",\"$.tags[1].value\"]");
        JsonNode object = OBJECT_MAPPER.readTree(result);
        assertThat(object.get("note").asText()).isEqualTo("保留");
        assertThat(OBJECT_MAPPER.convertValue(object.get("tags"), TAG_LIST_TYPE)).containsExactly(
                Map.of("key", "系列", "value", "星海"),
                Map.of("key", "系列", "value", "星海"),
                Map.of("key", "作者", "value", "山田"),
                Map.of("key", "语言", "value", "中文"));
    }

    @Test
    void shouldMoveKeyAndValueMatchesOnceWhilePreservingTagAttributes() throws Exception {
        String original = "{\"tags\":[{\"key\":\"作者\",\"value\":\"山田\"},{\"key\":\"重点\",\"color\":\"amber\"},{\"key\":\"重点\",\"value\":\"重点\",\"color\":\"rose\"},{\"key\":\"分类\",\"value\":\"重点\"},{\"key\":\"语言\",\"value\":\"中文\"}]}";
        String result = ProjectSearchSupport.prioritizeMetadata(original,
                "[\"$.tags[3].value\",\"$.tags[2].value\",\"$.tags[2].key\",\"$.tags[1].key\"]");
        JsonNode tags = OBJECT_MAPPER.readTree(original).get("tags");
        assertThat(OBJECT_MAPPER.readTree(result).get("tags"))
                .containsExactly(tags.get(1), tags.get(2), tags.get(3), tags.get(0), tags.get(4));
    }

    /** 无命中或空输入时保留原始 JSON 格式。 */
    @Test
    void shouldPreserveNonMatchingMetadata() {
        String original = "{ \"tags\": [] }";
        assertThat(ProjectSearchSupport.prioritizeMetadata(original, "[]")).isEqualTo(original);
        assertThat(ProjectSearchSupport.prioritizeMetadata(original, null)).isEqualTo(original);
        assertThat(ProjectSearchSupport.prioritizeMetadata(original, " ")).isEqualTo(original);
        assertThat(ProjectSearchSupport.prioritizeMetadata(null, "[\"$.tags[0].key\"]")).isNull();
        assertThat(ProjectSearchSupport.prioritizeMetadata("{\"note\":\"x\"}", "[\"$.tags[0].key\"]"))
                .isEqualTo("{\"note\":\"x\"}");
    }

    /** 重排 tags 时保留顶层与嵌套显式 null 字段。 */
    @Test
    void shouldPreserveExplicitNullFieldsWhenReorderingTags() throws Exception {
        String original = "{\"note\":null,\"publication\":{\"year\":null},\"tags\":[{\"key\":\"作者\",\"value\":\"山田\"},{\"key\":\"系列\",\"value\":\"星海\"}]}";
        String result = ProjectSearchSupport.prioritizeMetadata(original, "[\"$.tags[1].value\"]");
        JsonNode object = OBJECT_MAPPER.readTree(result);
        assertThat(object.has("note")).isTrue();
        assertThat(object.get("note").isNull()).isTrue();
        assertThat(object.get("publication").has("year")).isTrue();
        assertThat(object.get("publication").get("year").isNull()).isTrue();
        assertThat(object.get("tags").get(0).get("key").asText()).isEqualTo("系列");
    }

    @Test
    void shouldThrowIllegalStateOnCorruptedJsonInPrioritizeMetadata() {
        assertThatThrownBy(() -> ProjectSearchSupport.prioritizeMetadata("{broken", "[\"$.tags[0].key\"]"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("企划搜索元数据解析失败");
    }

    /** 第十项命中不能误将第一项前置。 */
    @Test
    void shouldNotConfuseTagIndices() throws Exception {
        var original = IntStream.rangeClosed(0, 10)
                .mapToObj(i -> Map.of("key", "tag", "value", Integer.toString(i))).toList();
        String result = ProjectSearchSupport.prioritizeMetadata(
                OBJECT_MAPPER.writeValueAsString(Map.of("tags", original)), "[\"$.tags[10].value\"]");
        assertThat(StreamSupport.stream(OBJECT_MAPPER.readTree(result).get("tags").spliterator(), false)
                .map(tag -> tag.get("value").asText()))
                .containsExactly("10", "0", "1", "2", "3", "4", "5", "6", "7", "8", "9");
    }

    /** 只命中自定义字段时不改 tags 或 fields 的保存顺序。 */
    @Test
    void shouldKeepCustomFieldsAndTagOrderWhenOnlyFieldsMatch() throws Exception {
        String result = ProjectSearchSupport.prioritizeMetadata(
                "{\"fields\":[{\"name\":\"作者\",\"value\":\"星海\"},{\"name\":\"语言\",\"value\":\"中文\"}],\"tags\":[{\"key\":\"作者\",\"value\":\"山田\"},{\"key\":\"系列\",\"value\":\"星海\"}]}",
                "[\"$.fields[0].value\"]");
        JsonNode object = OBJECT_MAPPER.readTree(result);
        assertThat(StreamSupport.stream(object.get("tags").spliterator(), false)
                .map(tag -> tag.get("key").asText()))
                .containsExactly("作者", "系列");
        assertThat(StreamSupport.stream(object.get("fields").spliterator(), false)
                .map(field -> field.get("name").asText()))
                .containsExactly("作者", "语言");
    }

    /** tag 前置时自定义字段仍保持原顺序。 */
    @Test
    void shouldReorderTagsWithoutMovingCustomFields() throws Exception {
        String result = ProjectSearchSupport.prioritizeMetadata(
                "{\"tags\":[{\"key\":\"作者\",\"value\":\"山田\"},{\"key\":\"系列\",\"value\":\"星海\"}],\"fields\":[{\"name\":\"作者\",\"value\":\"星海\"},{\"name\":\"语言\",\"value\":\"中文\"}]}",
                "[\"$.tags[1].value\",\"$.fields[0].value\"]");
        JsonNode object = OBJECT_MAPPER.readTree(result);
        assertThat(object.get("tags").get(0).get("key").asText()).isEqualTo("系列");
        assertThat(object.get("fields").get(0).get("name").asText()).isEqualTo("作者");
        assertThat(object.get("fields").get(1).get("value").asText()).isEqualTo("中文");
    }
}
