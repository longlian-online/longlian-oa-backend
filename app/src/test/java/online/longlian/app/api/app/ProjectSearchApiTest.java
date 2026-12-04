package online.longlian.app.api.app;

import com.fasterxml.jackson.databind.JsonNode;
import io.restassured.response.Response;
import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.result.ResultCode;
import online.longlian.common.enumeration.FileProcessStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;

class ProjectSearchApiTest extends BaseApiTest {

    private String token;

    @BeforeEach
    void prepareSearchData() {
        createUserWithOrganization(1L, "searchuser", "123456", "search@example.com", 1L, 1L, "ORG_USER");
        jdbcTemplate.update("INSERT INTO project_type (id, org_id, name, status, creator_id) VALUES (1, 1, '漫画', 1, 1)");
        token = loginAs("searchuser", "123456");
    }

    /** 简繁关键词双向匹配名称和别名，展示及数据库均保留原文。 */
    @Test
    void shouldSearchSimplifiedAndTraditionalTitlesAndAliases() {
        createProject(1, "銀色的結晶", "one", metadata());
        createProject(2, "银色的结晶", "two", metadata());
        createProject(3, "其他企划", "結晶物語", metadata());
        createProject(4, "普通企划", "结晶故事", metadata());

        for (String keyword : List.of("结晶", "結晶")) {
            search(keyword).then().statusCode(200)
                    .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                    .body("data.total", equalTo(4))
                    .body("data.list.id", equalTo(List.of("2", "1", "4", "3")))
                    .body("data.list[1].title", equalTo("銀色的結晶"))
                    .body("data.list[2].alias", equalTo("结晶故事"));
        }
        assertThat(jdbcTemplate.queryForObject("SELECT title FROM project WHERE id = 1", String.class))
                .isEqualTo("銀色的結晶");
    }

    /** 扩展候选不重复计分或返回记录，原文精确命中仍优先，分页总数准确。 */
    @Test
    void shouldPreserveExactMatchRankingAndPaginateExpandedMatches() {
        createProject(1, "结晶", "one", metadata());
        createProject(2, "結晶", "two", metadata());
        createProject(3, "结晶與結晶", "three", metadata());

        search("结晶").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(3)).body("data.list.id", equalTo(List.of("1", "3", "2")));
        search("結晶").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(3)).body("data.list.id", equalTo(List.of("2", "3", "1")));
        authRequest(token).queryParam("keyword", "结晶").queryParam("pageSize", 1).queryParam("pageNum", 3)
                .get("/app/projects").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(3)).body("data.list.id", equalTo(List.of("2")));
    }

    /** 扩展后的名称条件仍将通配符作为字面值，元信息不扩展简繁。 */
    @Test
    void shouldEscapeExpandedKeywordsAndKeepMetadataSearchLiteral() {
        createProject(1, "銀色的結晶50%_!", "one", metadata());
        createProject(2, "結晶5000", "two", metadata());
        createProject(3, "其他企划", "three", metadata("系列", "結晶"));

        search("结晶50%_!").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(1)).body("data.list.id", equalTo(List.of("1")));
        search("结晶").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(2)).body("data.list.id", equalTo(List.of("2", "1")));
        search("結晶").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(3)).body("data.list.id", equalTo(List.of("2", "1", "3")));
    }

    /** 扩展条件仍受组织、企划类型和可见状态约束。 */
    @Test
    void shouldRestrictExpandedMatchesToVisibleProjectsOfRequestedType() {
        createProject(1, "銀色的結晶", "one", metadata());
        createProject(2, "銀色的結晶", "two", metadata());
        createProject(3, "銀色的結晶", "three", metadata());
        createProject(4, "銀色的結晶", "four", metadata());
        createProject(5, "銀色的結晶", "five", metadata());
        jdbcTemplate.update("UPDATE project SET resource_status = 0 WHERE id = 2");
        jdbcTemplate.update("UPDATE project SET deleted_at = NOW() WHERE id = 3");
        jdbcTemplate.update("UPDATE project SET org_id = 2 WHERE id = 4");
        jdbcTemplate.update("INSERT INTO project_type (id, org_id, name, status, creator_id) VALUES (2, 1, '小说', 1, 1)");
        jdbcTemplate.update("UPDATE project SET type_id = 2 WHERE id = 5");

        authRequest(token).queryParam("keyword", "结晶").queryParam("projectType", "漫画")
                .get("/app/projects").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(1)).body("data.list.id", equalTo(List.of("1")));
    }

    /** 中文子串按标题、别名、元数据的权重排序，多字段命中累加。 */
    @Test
    void shouldRankChineseMatchesByFieldWeightsAndCombineHits() {
        createProject(1, "星海远征", "Voyage", metadata());
        createProject(2, "银河旅行", "星海之旅", metadata());
        createProject(3, "遥远世界", "World", metadata("series", "星海"));
        createProject(4, "星海设定", "星海故事", metadata("series", "星海"));

        search(" 星海 ").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(4))
                .body("data.list.id", equalTo(List.of("4", "1", "2", "3")))
                .body("data.list[2].alias", equalTo("星海之旅"));
    }

    @Test
    void shouldReturnCurrentOrganizationOwnerSubmissionWhenSearching() {
        jdbcTemplate.update("UPDATE `user` SET nickname = ? WHERE id = 1", "搜索昵称");
        jdbcTemplate.update("UPDATE organization_member SET last_submitted_at = ? WHERE id = 1",
                java.sql.Timestamp.valueOf("2026-10-24 09:30:00"));
        createProject(1, "星海远征", "Voyage", metadata());

        Response response = search("星海");

        response.then().statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()));
        assertThat((String) response.path("data.list[0].creatorNickname")).isEqualTo("搜索昵称");
        assertThat((String) response.path("data.list[0].creatorLastSubmittedAt"))
                .isEqualTo("2026-10-24 09:30:00");
        assertThat(response.asString()).doesNotContain("searchuser");
    }

    /** 英文完整关键词命中按 5/3/1 字段权重排序。 */
    @Test
    void shouldRankEnglishMatchesByFieldWeights() {
        createProject(1, "Database guide", "Guide", metadata());
        createProject(2, "Galaxy travel", "Database voyage", metadata());
        createProject(3, "Distant world", "World", metadata("series", "Database"));

        search("database").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(3))
                .body("data.list.id", equalTo(List.of("1", "2", "3")));
    }

    /** 标题和别名完全匹配获得额外加分，短词也能入选。 */
    @Test
    void shouldBoostExactTitleAndAliasMatches() {
        createProject(1, "星海", "one", metadata());
        createProject(2, "银河旅行", "星海", metadata());
        createProject(3, "星海远征", "three", metadata());

        search("星海").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.list.id", equalTo(List.of("1", "2", "3")));
    }

    /** 重复命中的 tags 稳定前置，顶层额外字段及数据库原值不变。 */
    @Test
    void shouldMoveMatchingTagsFirstWithoutChangingStoredJson() {
        String original = "{\"note\":\"保留\",\"tags\":[{\"key\":\"作者\",\"value\":\"山田\"},{\"key\":\"系列\",\"value\":\"星海\"},{\"key\":\"语言\",\"value\":\"中文\"},{\"key\":\"系列\",\"value\":\"星海\"}]}";
        createProject(1, "星海远征", "Voyage", original);

        Response response = search("星海");
        response.then().statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.list", hasSize(1));
        JsonNode returned = readJson(response.jsonPath().getString("data.list[0].metadata"));
        assertThat(returned.get("note").asText()).isEqualTo("保留");
        assertThat(java.util.stream.StreamSupport.stream(returned.get("tags").spliterator(), false)
                .map(tag -> tag.get("key").asText()))
                .containsExactly("系列", "系列", "作者", "语言");
        assertThat(jdbcTemplate.queryForObject("SELECT metadata FROM project WHERE id = 1", String.class))
                .isEqualTo(original);
    }

    /** 重排 tags 时保留顶层额外字段及其嵌套显式 null。 */
    @Test
    void shouldPreserveNullExtraFieldsWhenReorderingTags() {
        String original = "{\"note\":null,\"publication\":{\"year\":null},\"tags\":[{\"key\":\"作者\",\"value\":\"山田\"},{\"key\":\"系列\",\"value\":\"星海\"}]}";
        createProject(1, "普通企划", "ordinary", original);
        Response response = search("星海");
        response.then().statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(1));
        JsonNode returned = readJson(response.jsonPath().getString("data.list[0].metadata"));
        assertThat(returned.has("note")).isTrue();
        assertThat(returned.get("note").isNull()).isTrue();
        assertThat(returned.get("publication").has("year")).isTrue();
        assertThat(returned.get("publication").get("year").isNull()).isTrue();
        assertThat(returned.get("tags").get(0).get("key").asText()).isEqualTo("系列");
        assertThat(jdbcTemplate.queryForObject("SELECT metadata FROM project WHERE id = 1", String.class))
                .isEqualTo(original);
    }

    @Test
    void shouldSearchTagKeysAndValuesButNotOtherMetadataFields() {
        createProject(1, "普通企划", "ordinary", metadata("database", "山田"));
        createProject(2, "遥远世界", "World", metadata("series", "database"));
        createProject(3, "纯标签企划", "pure", "{\"tags\":[{\"key\":\"database\"}]}");
        createProject(4, "空值企划", "empty", metadata("database", ""));
        createProject(5, "其他信息企划", "extra", "{\"note\":\"database\",\"publication\":{\"value\":\"database\"},\"tags\":[{\"key\":\"作者\",\"value\":\"山田\"}]}");
        search("database").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(4)).body("data.list.id", equalTo(List.of("4", "3", "2", "1")));
    }

    /** 空 tags 和空 value 不影响标题命中，也不产生额外元数据命中。 */
    @Test
    void shouldHandleEmptyTagsAndValues() {
        createProject(1, "星海远征", "one", "{\"tags\":[]}");
        createProject(2, "普通企划", "two", metadata("语言", ""));
        search("星海").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(1)).body("data.list.id", equalTo(List.of("1")))
                .body("data.list[0].metadata", equalTo("{\"tags\":[]}"));
    }

    /** 数据库匹配大小写与重音后，将对应 tag 前置。 */
    @Test
    void shouldSearchMetadataIgnoringCaseAndAccents() {
        createProject(1, "遥远世界", "World", metadata("author", "山田", "series", "CAFÉ"));
        createProject(2, "普通企划", "ordinary", metadata("author", "山田", "CAFÉ", "其他"));
        Response response = search("cafe");
        response.then().statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(2)).body("data.list.id", equalTo(List.of("2", "1")));
        assertThat(readJson(response.jsonPath().getString("data.list[0].metadata"))
                .get("tags").get(0).get("key").asText()).isEqualTo("CAFÉ");
        assertThat(readJson(response.jsonPath().getString("data.list[1].metadata"))
                .get("tags").get(0).get("key").asText()).isEqualTo("series");
    }

    /** tag 必须匹配完整关键词，不接受子串或拆词命中。 */
    @Test
    void shouldSearchOnlyWholeTagKeysAndValuesWithCompleteKeyword() {
        createProject(1, "遥远世界", "World", metadata("series", "database performance"));
        createProject(2, "普通企划", "ordinary", metadata("series", "database"));
        createProject(3, "普通企划", "neutral", metadata("series", "database performance guide"));
        createProject(4, "普通企划", "other", metadata("first", "database", "second", "performance"));
        createProject(5, "纯标签企划", "pure", metadata("database performance", ""));
        createProject(6, "其他企划", "extra", metadata("database performance guide", ""));
        search(" database performance ").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(2)).body("data.list.id", equalTo(List.of("5", "1")));
    }

    @Test
    void shouldPrioritizeKeyAndValueMatchesOnceWithoutIncreasingTagWeight() {
        String original = "{\"tags\":[{\"key\":\"作者\",\"value\":\"山田\"},{\"key\":\"重点\",\"color\":\"amber\"},{\"key\":\"重点\",\"value\":\"重点\",\"color\":\"rose\"},{\"key\":\"分类\",\"value\":\"重点\"},{\"key\":\"语言\",\"value\":\"中文\"}]}";
        createProject(1, "普通企划", "one", original);
        createProject(2, "其他企划", "two", metadata("分类", "重点"));

        Response response = search("重点");
        response.then().statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(2)).body("data.list.id", equalTo(List.of("2", "1")));
        JsonNode tags = readJson(original).get("tags");
        assertThat(readJson(response.jsonPath().getString("data.list[1].metadata")).get("tags"))
                .containsExactly(tags.get(1), tags.get(2), tags.get(3), tags.get(0), tags.get(4));
        assertThat(jdbcTemplate.queryForObject("SELECT metadata FROM project WHERE id = 1", String.class))
                .isEqualTo(original);
    }

    /** 标题别名匹配完整关键词子串，不能将无空白文本按拆词召回。 */
    @Test
    void shouldMatchCompleteTitleAndAliasKeywordWithoutPartialTagHits() {
        String original = metadata("author", "山田", "series", "foobar");
        createProject(1, "prefix foo bar suffix", "ordinary", original);
        createProject(2, "普通企划", "prefix foo bar suffix", metadata());
        createProject(3, "foobar", "ordinary", original);
        Response response = search("foo bar");
        response.then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(2))
                .body("data.list.id", equalTo(List.of("1", "2")))
                .body("data.list[0].metadata", equalTo(original));
    }

    /** 中文关键词不能拆词召回标题别名，也不能跨 tag 拼接命中。 */
    @Test
    void shouldRejectSeparateChineseTermMatchesAcrossFields() {
        createProject(1, "星海远征", "voyage", metadata());
        createProject(2, "普通企划", "银河之旅", metadata());
        createProject(3, "普通企划", "world", metadata("series", "星海", "tag", "银河"));
        search("星海 银河").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(0)).body("data.list", hasSize(0));
    }

    /** 英文短词组合仅在整个 tag value 相等时命中，并稳定前置重复命中项。 */
    @Test
    void shouldMatchWholeMultiwordTagAndMoveDuplicateMatchesFirst() {
        createProject(1, "Go project", "voyage", metadata());
        createProject(2, "普通企划", "OA system", metadata());
        createProject(3, "普通企划", "world", metadata("first", "other", "second", "Go OA", "third", "go oa"));
        createProject(4, "普通企划", "neutral", metadata("first", "Go language", "second", "OA tool"));
        Response response = search("go oa");
        response.then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(1)).body("data.list.id", equalTo(List.of("3")));
        assertThat(java.util.stream.StreamSupport.stream(
                readJson(response.jsonPath().getString("data.list[0].metadata")).get("tags").spliterator(), false)
                .map(tag -> tag.get("value").asText()))
                .containsExactly("Go OA", "go oa", "other");
    }

    /** 英文长短词不能通过全文搜索或拆词单独召回企划。 */
    @Test
    void shouldRejectSeparateEnglishTermMatchesAcrossFields() {
        createProject(1, "Database guide", "guide", metadata());
        createProject(2, "普通企划", "OA system", metadata());
        createProject(3, "普通企划", "world", metadata("series", "OA"));
        search("database OA").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(0)).body("data.list", hasSize(0));
    }


    /** 子串搜索支持单字、英文短词和全文停用词。 */
    @Test
    void shouldPreserveShortWordAndStopwordSearch() {
        createProject(1, "海洋日记", "go", metadata("series", "the"));

        for (String keyword : List.of("海", "go", "the")) {
            search(keyword).then().statusCode(200)
                    .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                    .body("data.total", equalTo(1)).body("data.list[0].id", equalTo("1"));
        }
    }

    /** 通配符按字面值查询，不能扩大为所有企划。 */
    @Test
    void shouldTreatPercentUnderscoreAndEscapeAsLiteralCharacters() {
        createProject(1, "50%", "one", metadata());
        createProject(2, "ordinary", "two", metadata("series", "_"));
        createProject(3, "exclamation!", "three", metadata());
        createProject(4, "other", "four", metadata());

        List<String> keywords = List.of("%", "_", "!");
        for (int i = 0; i < keywords.size(); i++) {
            search(keywords.get(i)).then().statusCode(200)
                    .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                    .body("data.total", equalTo(1))
                    .body("data.list[0].id", equalTo(Integer.toString(i + 1)));
        }
    }

    /** tag 中的通配符与转义字符必须整值字面匹配，不能扩大匹配范围。 */
    @Test
    void shouldMatchLiteralTagWildcardsOnlyAsWholeKeyOrValue() {
        createProject(1, "普通企划", "ordinary", metadata("series", "50%_!"));
        createProject(2, "普通企划", "neutral", metadata("series", "50xx!"));
        createProject(3, "普通企划", "other", metadata("series", "prefix50%_!suffix"));
        createProject(4, "纯标签企划", "pure", metadata("50%_!", ""));
        createProject(5, "其他企划", "extra", metadata("prefix50%_!suffix", ""));
        search("50%_!").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(2)).body("data.list.id", equalTo(List.of("4", "1")));
    }

    /** 组织作用域、禁用状态与软删除同时约束全部搜索分支。 */
    @Test
    void shouldExcludeOtherOrganizationsDisabledAndDeletedProjects() {
        for (int i = 1; i <= 4; i++) {
            createProject(i, "普通企划", "ordinary", i % 2 == 0 ? metadata("星海", "") : metadata("series", "星海"));
        }
        jdbcTemplate.update("UPDATE project SET org_id = 2 WHERE id = 2");
        jdbcTemplate.update("UPDATE project SET resource_status = 0 WHERE id = 3");
        jdbcTemplate.update("UPDATE project SET deleted_at = NOW() WHERE id = 4");

        search("星海").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(1)).body("data.list.id", equalTo(List.of("1")));
    }

    /** 类型过滤同样作用于元数据命中结果。 */
    @Test
    void shouldFilterSearchResultsByProjectType() {
        createProject(1, "普通企划", "one", metadata("series", "星海"));
        createProject(2, "普通企划", "two", metadata("series", "星海"));
        jdbcTemplate.update("INSERT INTO project_type (id, org_id, name, status, creator_id) VALUES (2, 1, '小说', 1, 1)");
        jdbcTemplate.update("UPDATE project SET type_id = 2 WHERE id = 2");

        authRequest(token).queryParam("keyword", "星海").queryParam("projectType", "漫画")
                .get("/app/projects").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(1)).body("data.list.id", equalTo(List.of("1")));
    }

    /** 数据库先排序再分页；超出末页时仍返回准确的总数。 */
    @Test
    void shouldPaginateRankedResultsAndKeepTotalOnEmptyPage() {
        createProject(1, "普通企划", "one", metadata("series", "星海"));
        createProject(2, "普通企划", "星海故事", metadata());
        createProject(3, "星海远征", "three", metadata());

        for (int page = 1; page <= 3; page++) {
            authRequest(token).queryParam("keyword", "星海").queryParam("pageSize", 1).queryParam("pageNum", page)
                    .get("/app/projects").then().statusCode(200)
                    .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                    .body("data.total", equalTo(3)).body("data.list", hasSize(1))
                    .body("data.list[0].id", equalTo(Integer.toString(4 - page)));
        }
        authRequest(token).queryParam("keyword", "星海").queryParam("pageSize", 1).queryParam("pageNum", 4)
                .get("/app/projects").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(3)).body("data.list", hasSize(0));
    }

    /** 同分按最近有新项目或最近提交排序，无记录时再按创建时间和 ID 排序。 */
    @Test
    void shouldUseRequestedTimeAndIdToBreakRelevanceTies() {
        for (int i = 1; i <= 3; i++) {
            createProject(i, "星海远征", "ordinary", metadata());
        }
        jdbcTemplate.update("UPDATE project SET created_at = '2026-01-01 00:00:00' WHERE id IN (1, 2)");
        jdbcTemplate.update("UPDATE project SET created_at = '2026-01-02 00:00:00' WHERE id = 3");
        jdbcTemplate.update(
                "INSERT INTO item (id, project_id, title, task_template_id, creator_id, created_at) VALUES "
                        + "(1, 1, '第1话', 1, 1, '2026-02-01 10:00:00'), "
                        + "(2, 2, '第1话', 1, 1, '2026-02-02 10:00:00')");
        jdbcTemplate.update(
                "INSERT INTO task_submission (id, project_id, item_id, task_instance_id, item_task_node_id, submitter_id, created_at) VALUES "
                        + "(1, 1, 1, 1, 1, 1, '2026-03-02 10:00:00'), "
                        + "(2, 2, 2, 2, 2, 1, '2026-03-01 10:00:00')");

        authRequest(token).queryParam("keyword", "星海").queryParam("sortByTime", "UPDATE").queryParam("orderDir", "DESC")
                .get("/app/projects").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.list.id", equalTo(List.of("2", "1", "3")));

        authRequest(token).queryParam("keyword", "星海").queryParam("sortByTime", "RECENT_SUBMISSION").queryParam("orderDir", "DESC")
                .get("/app/projects").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.list.id", equalTo(List.of("1", "2", "3")));
    }

    /** 空白关键词保留原有时间排序和元数据文本。 */
    @Test
    void shouldKeepOriginalListBehaviorWithoutKeyword() {
        String metadata = "{ \"tags\": [{\"key\":\"series\",\"value\":\"星海\"}] }";
        createProject(1, "星海", "one", metadata);
        createProject(2, "普通企划", "two", metadata());
        jdbcTemplate.update("UPDATE project SET created_at = '2025-01-01' WHERE id = 1");
        jdbcTemplate.update("UPDATE project SET created_at = '2026-01-01' WHERE id = 2");

        search("  ").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.list.id", equalTo(List.of("2", "1")))
                .body("data.list[1].metadata", equalTo(metadata));
    }

    /** 创建和修改后直接搜索当前 tags 值，无需同步或回填。 */
    @Test
    void shouldSearchCreatedAndUpdatedMetadataImmediately() {
        createResource(1L, 1L, 1L);
        jdbcTemplate.update("UPDATE resource SET biz_type = 'cover', storage_key = 'cover/1.png', process_status = ? WHERE id = 1",
                FileProcessStatus.Uploaded.getCode());
        authRequest(token).body(Map.of("title", "普通企划", "alias", "ordinary", "typeId", "1",
                        "metadata", metadata("series", "Oldtoken"), "description", "简介", "coverFileId", "1"))
                .post("/app/projects").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));
        Long projectId = jdbcTemplate.queryForObject("SELECT id FROM project", Long.class);
        search("oldtoken").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode())).body("data.total", equalTo(1));

        authRequest(token).body(Map.of("title", "普通企划", "alias", "ordinary",
                        "metadata", metadata("series", "Newtoken"), "description", "简介"))
                .put("/app/projects/" + projectId).then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));
        search("oldtoken").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode())).body("data.total", equalTo(0));
        search("newtoken").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode())).body("data.total", equalTo(1));
    }

    /** 无会话时不允许使用搜索接口。 */
    @Test
    void shouldRejectSearchWithoutAuthentication() {
        request().queryParam("keyword", "星海").get("/app/projects").then().statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));
    }

    /** 关键词超过上限时返回参数错误。 */
    @Test
    void shouldRejectOverlongSearchKeyword() {
        search("a".repeat(51)).then().statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    /** 不存在的企划类型不应被静默忽略。 */
    @Test
    void shouldRejectUnknownProjectTypeDuringSearch() {
        authRequest(token).queryParam("keyword", "星海").queryParam("projectType", "不存在")
                .get("/app/projects").then().statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    /** 注入文本按完整关键词绑定，不能拆词或扩大到全部记录。 */
    @Test
    void shouldBindSearchKeywordAsData() {
        createProject(1, "普通企划", "ordinary", metadata());
        createProject(2, "' OR 1=1 --", "neutral", metadata());

        search("' OR 1=1 --").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(1)).body("data.list.id", equalTo(List.of("2")));
    }

    /** 自定义字段按完整 name/value 命中，不匹配子串或其他 metadata，也不改保存顺序。 */
    @Test
    void shouldSearchWholeCustomFieldNamesAndValues() {
        String original = "{\"tags\":[{\"key\":\"系列\",\"value\":\"山田\"}],\"fields\":[{\"name\":\"作者\",\"value\":\"xxxx\"},{\"name\":\"语言\",\"value\":\"\"}]}";
        createProject(1, "普通企划", "ordinary", original);
        createProject(2, "标题企划", "alias", "{\"tags\":[],\"fields\":[{\"name\":\"系列\",\"value\":\"星海远征\"}]}");
        createProject(3, "其他信息", "extra", "{\"note\":\"xxxx\",\"publication\":{\"value\":\"xxxx\"},\"tags\":[{\"key\":\"语言\",\"value\":\"日文\"}]}");
        createProject(4, "子串企划", "partial", "{\"tags\":[],\"fields\":[{\"name\":\"作者简介\",\"value\":\"xxxx-long\"}]}");
        createProject(5, "xxxx", "exact", "{\"tags\":[]}");

        Response byValue = search("xxxx");
        byValue.then().statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(2)).body("data.list.id", equalTo(List.of("5", "1")));
        JsonNode returned = readJson(byValue.jsonPath().getString("data.list[1].metadata"));
        assertThat(java.util.stream.StreamSupport.stream(returned.get("fields").spliterator(), false)
                .map(field -> field.get("name").asText()))
                .containsExactly("作者", "语言");
        assertThat(returned.get("tags").get(0).get("key").asText()).isEqualTo("系列");
        assertThat(jdbcTemplate.queryForObject("SELECT metadata FROM project WHERE id = 1", String.class))
                .isEqualTo(original);

        search("作者").then().statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(1)).body("data.list.id", equalTo(List.of("1")));
        search("语言").then().statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(2)).body("data.list.id", equalTo(List.of("3", "1")));
        search("星海").then().statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(0));
        search("星海远征").then().statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(1)).body("data.list.id", equalTo(List.of("2")));
    }

    /** 自定义字段与 tag 同时命中只记一次元数据分，且不越过标题命中。 */
    @Test
    void shouldScoreCustomFieldHitsOnceAlongsideTags() {
        createProject(1, "普通企划", "one",
                "{\"tags\":[{\"key\":\"重点\",\"value\":\"其他\"}],\"fields\":[{\"name\":\"重点\",\"value\":\"重点\"},{\"name\":\"分类\",\"value\":\"重点\"}]}");
        createProject(2, "其他企划", "two", "{\"tags\":[{\"key\":\"分类\",\"value\":\"重点\"}]}");
        createProject(3, "重点", "three", "{\"tags\":[]}");

        search("重点").then().statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(3)).body("data.list.id", equalTo(List.of("3", "2", "1")));
    }

    /** 字段比较忽略大小写和重音，通配符按字面值匹配。 */
    @Test
    void shouldSearchCustomFieldsLiterallyIgnoringCaseAndAccents() {
        createProject(1, "普通企划", "one", "{\"tags\":[],\"fields\":[{\"name\":\"CAFÉ\",\"value\":\"山田\"}]}");
        createProject(2, "其他企划", "two", "{\"tags\":[],\"fields\":[{\"name\":\"进度\",\"value\":\"50%_!\"}]}");
        createProject(3, "扩大企划", "three", "{\"tags\":[],\"fields\":[{\"name\":\"进度\",\"value\":\"5000\"}]}");

        search("cafe").then().statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(1)).body("data.list.id", equalTo(List.of("1")));
        search("50%_!").then().statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(1)).body("data.list.id", equalTo(List.of("2")));
    }

    /** 其他组织不能靠自定义字段搜到本组织企划。 */
    @Test
    void shouldHideCustomFieldMatchesFromAnotherOrganization() {
        createProject(1, "普通企划", "ordinary", "{\"tags\":[],\"fields\":[{\"name\":\"作者\",\"value\":\"xxxx\"}]}");
        createUserWithOrganization(2L, "outsider", "123456", "outsider@example.com", 2L, 2L, "ORG_USER");
        jdbcTemplate.update("INSERT INTO project_type (id, org_id, name, status, creator_id) VALUES (2, 2, '漫画', 1, 2)");

        authRequest(loginAs("outsider", "123456"), 2L).queryParam("keyword", "xxxx")
                .get("/app/projects").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(0));
        authRequest(token, 1L).queryParam("keyword", "xxxx").get("/app/projects").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(1)).body("data.list.id", equalTo(List.of("1")));
    }

    private Response search(String keyword) {
        return authRequest(token).queryParam("keyword", keyword).get("/app/projects");
    }

    private String metadata(String... entries) {
        var tags = new java.util.ArrayList<Map<String, String>>();
        for (int i = 0; i < entries.length; i += 2) {
            tags.add(Map.of("key", entries[i], "value", entries[i + 1]));
        }
        return writeJson(Map.of("tags", tags));
    }

    private void createProject(long id, String title, String alias, String metadata) {
        jdbcTemplate.update("INSERT INTO project (id, org_id, type_id, title, alias, metadata, creator_id, leader_id, created_at, updated_at) "
                        + "VALUES (?, 1, 1, ?, ?, ?, 1, 1, '2026-01-01', '2026-01-01')",
                id, title, alias, metadata);
    }
}
