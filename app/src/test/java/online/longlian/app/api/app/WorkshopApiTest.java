package online.longlian.app.api.app;

import io.restassured.response.Response;
import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.result.ResultCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.*;

public class WorkshopApiTest extends BaseApiTest {

    @ParameterizedTest
    @CsvSource({
            "RECENT_SUBMISSION, 20, 10, 40, 30",
            "CREATED_DESC, 40, 30, 20, 10",
            "CREATED_ASC, 10, 20, 30, 40"
    })
    void shouldSortAcrossPagesWithStableTies(String sortBy, String first, String second,
            String third, String fourth) {
        String token = createSortingFixture();
        authRequest(token).body(Map.of("pageNum", 1, "pageSize", 2, "sortBy", sortBy))
                .post("/app/workshop/list").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode())).body("data.total", equalTo(4))
                .body("data.list.id", contains(first, second));
        authRequest(token).body(Map.of("pageNum", 2, "pageSize", 2, "sortBy", sortBy))
                .post("/app/workshop/list").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode())).body("data.total", equalTo(4))
                .body("data.list.id", contains(third, fourth));
    }

    @Test
    void shouldDefaultToLatestSubmissionAndDisplayMatchingSubmitter() {
        String token = createSortingFixture();
        authRequest(token).body(Map.of("pageNum", 1, "pageSize", 10))
                .post("/app/workshop/list").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.list.id", contains("20", "10", "40", "30"))
                .body("data.list[0].lastSubmitterAt", equalTo("2026-10-03 12:00:00"))
                .body("data.list[0].lastSubmitterUsername", equalTo("submitter"))
                .body("data.list[1].lastSubmitterAt", equalTo("2026-10-01 12:00:00"))
                .body("data.list[2].lastSubmitterAt", nullValue());
    }

    @Test
    void shouldKeepAllFiltersWhenSorting() {
        String token = createSortingFixture();
        jdbcTemplate.update("UPDATE project SET creator_id = 2, leader_id = 2 WHERE id = 20");
        jdbcTemplate.update("UPDATE project SET type_id = 2 WHERE id = 40");
        authRequest(token).body(Map.of("pageNum", 1, "pageSize", 2, "sortBy", "CREATED_ASC",
                        "keyword", "企划", "projectType", "漫画", "isMyCreated", true))
                .post("/app/workshop/list").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode())).body("data.total", equalTo(2))
                .body("data.list.id", contains("10", "30"));
    }

    @Test
    void shouldRejectInvalidSortBy() {
        String token = createSortingFixture();
        authRequest(token).body(Map.of("sortBy", "created_at; DROP TABLE project"))
                .post("/app/workshop/list").then().statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
        authRequest(token).body("{\"sortBy\":null}")
                .post("/app/workshop/list").then().statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    private String createSortingFixture() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        createTestUser(2L, "submitter", "123456", "submitter@example.com");
        jdbcTemplate.update("INSERT INTO project_type (id, org_id, name, creator_id) VALUES (1, 1, '漫画', 1)");
        for (long id : List.of(10L, 20L, 30L, 40L, 50L, 60L, 70L, 80L, 90L)) {
            String createdAt = id <= 20 ? "2026-09-01 12:00:00" : "2026-09-02 12:00:00";
            jdbcTemplate.update("INSERT INTO project (id, org_id, type_id, title, creator_id, leader_id, created_at) VALUES (?, ?, 1, ?, 1, 1, ?)",
                    id, id == 60 ? 2L : 1L, "企划" + id, createdAt);
            jdbcTemplate.update("INSERT INTO project_workshop (id, project_id, user_id) VALUES (?, ?, ?)",
                    id, id, id == 50 ? 2L : 1L);
        }
        jdbcTemplate.update("UPDATE project SET resource_status = 0 WHERE id = 70");
        jdbcTemplate.update("UPDATE project_workshop SET deleted_at = NOW() WHERE project_id = 80");
        jdbcTemplate.update("UPDATE project SET deleted_at = NOW() WHERE id = 90");
        insertSortingSubmission(1, 10, 1, "2026-10-01 12:00:00");
        insertSortingSubmission(2, 20, 1, "2026-10-02 12:00:00");
        insertSortingSubmission(3, 20, 2, "2026-10-03 12:00:00");
        insertSortingSubmission(4, 20, 1, "2026-10-03 12:00:00");
        jdbcTemplate.update("UPDATE task_submission SET deleted_at = NOW() WHERE id = 4");
        insertSortingSubmission(5, 30, 1, "2026-10-04 12:00:00");
        jdbcTemplate.update("UPDATE task_submission SET deleted_at = NOW() WHERE id = 5");
        return loginAs("orgadmin", "123456");
    }

    private void insertSortingSubmission(long id, long projectId, long submitterId, String createdAt) {
        jdbcTemplate.update("INSERT INTO task_submission (id, project_id, item_id, task_instance_id, item_task_node_id, submitter_id, created_at) "
                        + "VALUES (?, ?, 1, 1, 1, ?, ?)", id, projectId, submitterId, createdAt);
    }

    @Test
    void shouldReturnLatestSubmissionPerProject() {
        createUserWithOrganization(1L, "creator", "123456", "creator@example.com", 1L, 1L, "ORG_ADMIN");
        createTestUser(2L, "submitter", "123456", "submitter@example.com");
        jdbcTemplate.update("UPDATE `user` SET nickname = ? WHERE id = ?", "画师小明", 2L);
        String token = loginAs("creator", "123456");
        for (long id = 1; id <= 3; id++) {
            jdbcTemplate.update("INSERT INTO project (id, org_id, type_id, title, creator_id) VALUES (?, 1, 1, ?, 1)",
                    id, "企划" + id);
            jdbcTemplate.update("INSERT INTO project_workshop (id, project_id, user_id) VALUES (?, ?, 1)", id, id);
        }
        jdbcTemplate.update("""
                INSERT INTO task_submission
                    (id, project_id, item_id, task_instance_id, item_task_node_id, submitter_id, status, created_at, deleted_at)
                VALUES
                    (1, 1, 1, 1, 1, 1, 1, '2026-01-01 10:00:00', NULL),
                    (2, 1, 1, 1, 1, 2, 1, '2026-01-02 10:00:00', NULL),
                    (3, 1, 1, 1, 1, 1, 1, '2026-01-03 10:00:00', '2026-01-04 10:00:00'),
                    (4, 3, 3, 3, 3, 1, 1, '2026-01-02 10:00:00', NULL),
                    (5, 3, 3, 3, 3, 2, 2, '2026-01-02 10:00:00', NULL)
                """);

        authRequest(token).body(Map.of("pageNum", 1, "pageSize", 10))
                .post("/app/workshop/list").then()
                .statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.list.find { it.id == '1' }.lastSubmitterUsername", equalTo("画师小明"))
                .body("data.list.find { it.id == '1' }.lastSubmitterAt", equalTo("2026-01-02 10:00:00"))
                .body("data.list.find { it.id == '2' }.lastSubmitterAt", nullValue())
                .body("data.list.find { it.id == '2' }.lastSubmitterUsername", nullValue())
                .body("data.list.find { it.id == '3' }.lastSubmitterUsername", equalTo("画师小明"))
                .body("data.list.find { it.id == '3' }.lastSubmitterAt", equalTo("2026-01-02 10:00:00"));
    }

    // ========== 成功路径 ==========

    /**
     * 分页查询工坊企划列表成功
     */
    @Test
    void shouldListWorkshopProjectsSuccessfully() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");

        Response response = authRequest(token)
                .body(Map.of("pageNum", 1, "pageSize", 10))
                .post("/app/workshop/list");

        response
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.list", notNullValue())
                .body("data.total", notNullValue());
    }

    /**
     * 查询工坊企划列表时不应返回已禁用企划
     */
    @Test
    void shouldExcludeDisabledProjectsFromWorkshopList() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");

        jdbcTemplate.update(
                "INSERT INTO `project` (id, org_id, type_id, title, status, resource_status, creator_id) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?)",
                1L, 1L, 1L, "启用企划", 1, 1, 1L);
        jdbcTemplate.update(
                "INSERT INTO `project` (id, org_id, type_id, title, status, resource_status, creator_id) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?)",
                2L, 1L, 1L, "禁用企划", 1, 0, 1L);
        jdbcTemplate.update(
                "INSERT INTO `project_workshop` (id, project_id, user_id) VALUES (?, ?, ?)",
                1L, 1L, 1L);
        jdbcTemplate.update(
                "INSERT INTO `project_workshop` (id, project_id, user_id) VALUES (?, ?, ?)",
                2L, 2L, 1L);

        authRequest(token)
                .body(Map.of("pageNum", 1, "pageSize", 10))
                .post("/app/workshop/list")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.list", hasSize(1))
                .body("data.list[0].title", equalTo("启用企划"))
                .body("data.total", equalTo(1));
    }

    /**
     * 按关键词筛选工坊企划列表成功
     */
    @Test
    void shouldListWorkshopProjectsWithKeywordFilter() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");

        jdbcTemplate.update(
                "INSERT INTO `project_type` (id, org_id, name, status, creator_id, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, ?, NOW(), NOW())",
                1L, 1L, "测试类型", 1, 1L
        );

        jdbcTemplate.update(
                "INSERT INTO `project` (id, org_id, type_id, title, alias, metadata, cover_file_id, description, status, creator_id, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NOW(), NOW())",
                1L, 1L, 1L, "测试企划", "alias", "{}", 0L, "描述", 1, 1L
        );

        jdbcTemplate.update(
                "INSERT INTO `project_workshop` (id, project_id, user_id, created_at, updated_at) VALUES (?, ?, ?, NOW(), NOW())",
                1L, 1L, 1L
        );

        Response response = authRequest(token)
                .body(Map.of(
                        "pageNum", 1,
                        "pageSize", 10,
                        "keyword", "测试"
                ))
                .post("/app/workshop/list");

        response
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.list", notNullValue());
    }

    /**
     * 按有效企划类型筛选工坊企划列表成功，并自动去除首尾空格
     */
    @Test
    void shouldListWorkshopProjectsWithProjectTypeFilter() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");

        jdbcTemplate.update(
                "INSERT INTO `project_type` (id, org_id, name, status, creator_id) VALUES (?, ?, ?, ?, ?)",
                1L, 1L, "漫画", 1, 1L);
        jdbcTemplate.update(
                "INSERT INTO `project_type` (id, org_id, name, status, creator_id) VALUES (?, ?, ?, ?, ?)",
                2L, 1L, "视频", 1, 1L);
        jdbcTemplate.update(
                "INSERT INTO `project` (id, org_id, type_id, title, creator_id) VALUES (?, ?, ?, ?, ?)",
                1L, 1L, 1L, "漫画企划", 1L);
        jdbcTemplate.update(
                "INSERT INTO `project` (id, org_id, type_id, title, creator_id) VALUES (?, ?, ?, ?, ?)",
                2L, 1L, 2L, "视频企划", 1L);
        jdbcTemplate.update(
                "INSERT INTO `project_workshop` (id, project_id, user_id) VALUES (?, ?, ?)",
                1L, 1L, 1L);
        jdbcTemplate.update(
                "INSERT INTO `project_workshop` (id, project_id, user_id) VALUES (?, ?, ?)",
                2L, 2L, 1L);

        authRequest(token)
                .body(Map.of("pageNum", 1, "pageSize", 10, "projectType", "  漫画  "))
                .post("/app/workshop/list")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.list", hasSize(1))
                .body("data.list[0].title", equalTo("漫画企划"))
                .body("data.total", equalTo(1));
    }

    /**
     * 使用不存在的企划类型筛选工坊时应返回参数错误
     */
    @Test
    void shouldFailListWorkshopProjectsWithUnknownProjectType() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");

        authRequest(token)
                .body(Map.of("pageNum", 1, "pageSize", 10, "projectType", "不存在的类型"))
                .post("/app/workshop/list")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    /**
     * 使用已禁用的企划类型筛选工坊时应返回参数错误
     */
    @Test
    void shouldFailListWorkshopProjectsWithDisabledProjectType() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");
        jdbcTemplate.update(
                "INSERT INTO `project_type` (id, org_id, name, status, creator_id) VALUES (?, ?, ?, ?, ?)",
                1L, 1L, "已禁用类型", 0, 1L);

        authRequest(token)
                .body(Map.of("pageNum", 1, "pageSize", 10, "projectType", "已禁用类型"))
                .post("/app/workshop/list")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    // ========== 认证失败 ==========

    /**
     * 未认证查询工坊企划列表失败
     */
    @Test
    void shouldFailListWorkshopWithoutAuth() {
        Response response = request()
                .body(Map.of("pageNum", 1, "pageSize", 10))
                .post("/app/workshop/list");

        response
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));
    }

    /**
     * Token无效查询工坊企划列表失败
     */
    @Test
    void shouldFailListWorkshopWithInvalidToken() {
        Response response = authRequest("invalid-token")
                .body(Map.of("pageNum", 1, "pageSize", 10))
                .post("/app/workshop/list");

        response
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));
    }

    // ========== 边界条件 ==========

    /**
     * 查询工坊企划列表时分页边界测试
     */
    @Test
    void shouldListWorkshopWithPaginationBoundaries() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");

        Response response = authRequest(token)
                .body(Map.of("pageNum", 0, "pageSize", 10))
                .post("/app/workshop/list");

        response
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    /**
     * 查询工坊企划列表时空数据应返回空列表
     */
    @Test
    void shouldListWorkshopWithEmptyResult() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");

        Response response = authRequest(token)
                .body(Map.of("pageNum", 1, "pageSize", 10))
                .post("/app/workshop/list");

        response
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.list", hasSize(0))
                .body("data.total", equalTo(0));
    }
}
