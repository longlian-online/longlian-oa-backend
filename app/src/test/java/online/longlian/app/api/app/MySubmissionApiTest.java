package online.longlian.app.api.app;

import io.restassured.response.Response;
import online.longlian.app.api.BaseApiTest;
import online.longlian.app.api.CosCdnApiTest;
import online.longlian.app.common.result.ResultCode;
import online.longlian.common.enumeration.FileProcessStatus;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

@CosCdnApiTest
class MySubmissionApiTest extends BaseApiTest {

    @Test
    void shouldListMySubmissionsNewestFirstWithFiltersPaginationAndAttachments() {
        String token = setupWorkshopData();

        // v1 提交并重置，v2 重新提交；再提交第二个任务
        createTaskResource(101L, 1L, 1L, 0L, FileProcessStatus.Uploaded);
        assertSuccess(submit(token, 1L, Map.of("summary", "v1初稿", "attachment", file(101L))));
        assertSuccess(authRequest(token).post("/app/task/instance/1/reset"));

        createTaskResource(102L, 1L, 1L, 0L, FileProcessStatus.Uploaded);
        assertSuccess(submit(token, 1L, Map.of("summary", "v2终稿", "attachment", file(102L))));

        assertSuccess(submit(token, 2L, Map.of("summary", "校对记录")));
        createTestUser(5L, "reviewer", "123456", "reviewer@example.com");
        jdbcTemplate.update(
                "UPDATE task_submission SET status = 2, reviewer_id = 5, " +
                        "reviewed_at = '2026-12-05 11:00:00', review_comment = '第 3 页漏字' " +
                        "WHERE task_instance_id = 2");

        // 明确排序时间，确保 DESC / ASC 顺序稳定
        jdbcTemplate.update("UPDATE task_submission SET created_at = '2026-12-01 10:00:00' WHERE task_instance_id = 1 AND version_no = 1");
        jdbcTemplate.update("UPDATE task_submission SET created_at = '2026-12-02 10:00:00' WHERE task_instance_id = 1 AND version_no = 2");
        jdbcTemplate.update("UPDATE task_submission SET created_at = '2026-12-03 10:00:00' WHERE task_instance_id = 2 AND version_no = 1");

        // 默认按提交时间倒序，返回全部 3 条；不内嵌附件读取链接
        Response all = authRequest(token).get("/app/task/instance/submissions/mine");
        all.then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(3))
                .body("data.list", hasSize(3))
                .body("data.list[0].instanceId", equalTo("2"))
                .body("data.list[0].status", equalTo("REJECTED"))
                .body("data.list[0].nodeName", equalTo("校对"))
                .body("data.list[0].reviewer.id", equalTo("5"))
                .body("data.list[0].reviewer.nickname", equalTo("reviewer"))
                .body("data.list[0].reviewComment", equalTo("第 3 页漏字"))
                .body("data.list[0].reviewedAt", notNullValue())
                .body("data.list[1].instanceId", equalTo("1"))
                .body("data.list[1].versionNo", equalTo(2))
                .body("data.list[1].status", equalTo("SUBMITTED"))
                .body("data.list[1].projectName", equalTo("星尘旅社"))
                .body("data.list[1].itemTitle", equalTo("第 42 话"))
                .body("data.list[1].slotIndex", equalTo(1))
                .body("data.list[1].slotTotal", equalTo(2))
                .body("data.list[1].fields.key", contains("summary", "attachment"))
                .body("data.list[1].fields[0].text", equalTo("v2终稿"))
                .body("data.list[1].fields[1].file.id", equalTo("102"))
                .body("data.list[1].fields[1].file.availability", equalTo("available"))
                .body("data.list[1].fields[1].file.readUrl", nullValue())
                .body("data.list[2].versionNo", equalTo(1))
                .body("data.list[2].status", equalTo("RESET"));
        org.assertj.core.api.Assertions.assertThat(all.asString()).doesNotContain("token=");

        // 状态筛选
        authRequest(token)
                .queryParam("status", "REJECTED")
                .get("/app/task/instance/submissions/mine")
                .then().statusCode(200)
                .body("data.total", equalTo(1))
                .body("data.list[0].status", equalTo("REJECTED"));

        // 关键词搜索（匹配节点名）
        authRequest(token)
                .queryParam("keyword", "校对")
                .get("/app/task/instance/submissions/mine")
                .then().statusCode(200)
                .body("data.total", equalTo(1))
                .body("data.list[0].nodeName", equalTo("校对"));

        // 升序 + 分页
        authRequest(token)
                .queryParam("sortDirection", "ASC")
                .queryParam("pageNum", 1)
                .queryParam("pageSize", 2)
                .get("/app/task/instance/submissions/mine")
                .then().statusCode(200)
                .body("data.total", equalTo(3))
                .body("data.list", hasSize(2))
                .body("data.list[0].status", equalTo("RESET"))
                .body("data.list[1].status", equalTo("SUBMITTED"));
    }

    @Test
    void shouldIsolateOrganizationsUsersAndDisabledProjects() {
        String token = setupWorkshopData();
        assertSuccess(submit(token, 1L, Map.of("summary", "我的提交")));

        // 其他用户的提交不应出现在当前用户历史中
        createTestUser(2L, "other", "123456", "other@example.com");
        createOrganizationMember(2L, 1L, 2L, "ORG_USER");
        jdbcTemplate.update("UPDATE task_instance SET assignee_id = 2 WHERE id = 2");
        String otherToken = loginAs("other", "123456");
        assertSuccess(submit(otherToken, 2L, Map.of("summary", "他人提交")));

        authRequest(token).get("/app/task/instance/submissions/mine").then().statusCode(200)
                .body("data.total", equalTo(1))
                .body("data.list[0].instanceId", equalTo("1"));

        // 切换组织后隔离
        createOrganization(2L, "其他组织");
        createOrganizationMember(3L, 2L, 1L, "ORG_ADMIN");
        authRequest(token, 2L).get("/app/task/instance/submissions/mine").then().statusCode(200)
                .body("data.total", equalTo(0))
                .body("data.list", empty());

        // 停用企划后不展示
        jdbcTemplate.update("UPDATE project SET resource_status = 0 WHERE id = 1");
        authRequest(token).get("/app/task/instance/submissions/mine").then().statusCode(200)
                .body("data.total", equalTo(0))
                .body("data.list", empty());
    }

    @Test
    void shouldEscapeLikeWildcardsInKeyword() {
        String token = setupWorkshopData();
        assertSuccess(submit(token, 1L, Map.of("summary", "正常提交")));

        authRequest(token)
                .queryParam("keyword", "%")
                .get("/app/task/instance/submissions/mine")
                .then().statusCode(200)
                .body("data.total", equalTo(0))
                .body("data.list", empty());
    }

    @Test
    void shouldRejectInvalidPageParameters() {
        String token = setupWorkshopData();

        authRequest(token)
                .queryParam("pageNum", 0)
                .get("/app/task/instance/submissions/mine")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));

        authRequest(token)
                .queryParam("pageSize", 51)
                .get("/app/task/instance/submissions/mine")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    private String setupWorkshopData() {
        createUserWithOrganization(1L, "owner", "123456", "owner@example.com", 1L, 1L, "ORG_ADMIN");
        jdbcTemplate.update("INSERT INTO project_type (id, org_id, name, status, creator_id) VALUES (1, 1, '漫画', 1, 1)");
        jdbcTemplate.update("INSERT INTO project " +
                "(id, org_id, type_id, title, alias, metadata, cover_file_id, description, status, creator_id) " +
                "VALUES (1, 1, 1, '星尘旅社', 'stardust', '{}', 0, '描述', 1, 1)");
        jdbcTemplate.update("INSERT INTO item (id, project_id, title, task_template_id, creator_id) " +
                "VALUES (1, 1, '第 42 话', 0, 1)");
        String schema = writeJson(List.of(
                field("summary", "概要", "text", false),
                field("attachment", "附件", "file", false)));
        jdbcTemplate.update("INSERT INTO base_task (id, org_id, name, meta_schema, status, creator_id) " +
                "VALUES (1, 1, '翻译', ?, 1, 1)", schema);
        jdbcTemplate.update("INSERT INTO item_task_flow (id, item_id, project_id, task_template_id, name) " +
                "VALUES (1, 1, 1, 1, '任务流')");
        // 阶段 1 有 2 个并行槽（翻译、校对）
        jdbcTemplate.update("INSERT INTO item_task_node " +
                "(id, item_task_flow_id, item_id, project_id, base_task_id, name, meta_schema, sort, parallel_sort) " +
                "VALUES (1, 1, 1, 1, 1, '翻译', ?, 1, 1)", schema);
        jdbcTemplate.update("INSERT INTO item_task_node " +
                "(id, item_task_flow_id, item_id, project_id, base_task_id, name, meta_schema, sort, parallel_sort) " +
                "VALUES (2, 1, 1, 1, 1, '校对', ?, 1, 2)", schema);
        jdbcTemplate.update("INSERT INTO task_instance " +
                "(id, project_id, item_id, item_task_node_id, task_flow_id, assignee_id, status) " +
                "VALUES (1, 1, 1, 1, 1, 1, 2)");
        jdbcTemplate.update("INSERT INTO task_instance " +
                "(id, project_id, item_id, item_task_node_id, task_flow_id, assignee_id, status) " +
                "VALUES (2, 1, 1, 2, 1, 1, 2)");
        return loginAs("owner", "123456");
    }

    private void createTaskResource(long id, long orgId, long creatorId, long taskId, FileProcessStatus status) {
        jdbcTemplate.update("INSERT INTO resource " +
                        "(id, org_id, storage_type, storage_key, file_name, file_ext, file_size, file_mime, " +
                        "biz_type, biz_id, process_status, creator_id) " +
                        "VALUES (?, ?, 3, ?, ?, 'pdf', 2048, 'application/pdf', 'task_submit', ?, ?, ?)",
                id, orgId, "task_submit/" + id + ".pdf", "成果" + id + ".pdf", taskId, status.getCode(), creatorId);
    }

    private Map<String, Object> field(String key, String label, String type, boolean required) {
        return Map.of("key", key, "label", label, "type", type, "required", required, "options", List.of());
    }

    private Map<String, String> file(long id) {
        return Map.of("fileId", Long.toString(id));
    }

    private Response submit(String token, long taskId, Map<String, ?> values) {
        return authRequest(token).body(Map.of("values", values)).post("/app/task/instance/" + taskId + "/submit");
    }
}
