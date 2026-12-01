package online.longlian.app.api.orgadmin;

import io.restassured.response.Response;
import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.result.ResultCode;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

import static org.hamcrest.Matchers.*;

public class OrgAdminProjectTypeApiTest extends BaseApiTest {

    @Test
    void shouldSortOnlyAppTypesByPriorityAndPreserveFilters() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        createOrganization(2L, "其他组织");
        String token = loginAs("orgadmin", "123456");
        jdbcTemplate.update("INSERT INTO project_type (id, org_id, name, priority, status, creator_id, created_at, deleted_at) VALUES " +
                "(1,1,'默认',0,1,1,'2026-01-01',NULL)," +
                "(2,1,'高优先级',10,1,1,'2026-01-02',NULL)," +
                "(3,1,'同优先级',10,1,1,'2026-01-03',NULL)," +
                "(4,1,'负优先级',-1,1,1,'2026-01-04',NULL)," +
                "(5,1,'禁用',100,0,1,'2026-01-05',NULL)," +
                "(6,2,'跨组织',100,1,1,'2026-01-06',NULL)," +
                "(7,1,'已删除',100,1,1,'2026-01-07','2026-01-08')");

        authRequest(token).get("/app/projects/types").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode())).body("data.id", contains("2", "3", "1", "4"));
        authRequest(token).get("/orgadmin/project-types?orderDir=DESC").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode())).body("data.list.id", contains("5", "4", "3", "2", "1"))
                .body("data.list.priority", contains(100, -1, 10, 10, 0));
    }

    @Test
    void shouldDefaultCreatePriorityAndPreserveOmittedUpdatePriority() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");
        authRequest(token).body(Map.of("name", "默认类型")).post("/orgadmin/project-types")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()));
        assertThat(jdbcTemplate.queryForObject("SELECT priority FROM project_type WHERE name = '默认类型'", Integer.class)).isZero();
        authRequest(token).body(Map.of("name", "优先类型", "priority", 20)).post("/orgadmin/project-types")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()));
        Long id = jdbcTemplate.queryForObject("SELECT id FROM project_type WHERE name = '优先类型'", Long.class);
        authRequest(token).body(Map.of("name", "重命名")).put("/orgadmin/project-types/" + id)
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()));
        assertThat(jdbcTemplate.queryForObject("SELECT priority FROM project_type WHERE id = ?", Integer.class, id)).isEqualTo(20);
        authRequest(token).body(Map.of("name", "重命名", "priority", 0)).put("/orgadmin/project-types/" + id)
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()));
        assertThat(jdbcTemplate.queryForObject("SELECT priority FROM project_type WHERE id = ?", Integer.class, id)).isZero();
        authRequest(token).body(Map.of("name", "重命名", "priority", -10)).put("/orgadmin/project-types/" + id)
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()));
        authRequest(token).get("/app/projects/types").then()
                .body("data.name", contains("默认类型", "重命名"));
    }

    @Test
    void shouldCreateAndUpdateProjectTypeAtNameLimit() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");
        String name = "企".repeat(20);

        authRequest(token).body(Map.of("name", name)).post("/orgadmin/project-types")
                .then().statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()));
        Long id = jdbcTemplate.queryForObject("SELECT id FROM project_type WHERE name = ?", Long.class, name);
        authRequest(token).body(Map.of("name", name)).put("/orgadmin/project-types/" + id)
                .then().statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()));
        authRequest(token).body(Map.of("name", name + "划")).put("/orgadmin/project-types/" + id)
                .then().statusCode(200).body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
        assertThat(jdbcTemplate.queryForObject("SELECT name FROM project_type WHERE id = ?", String.class, id))
                .isEqualTo(name);
    }

    @Test
    void shouldShortenLegacyLongNameWithoutChangingReferencesOrPriority() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");
        jdbcTemplate.update("INSERT INTO project_type (id, org_id, name, priority, status, creator_id) VALUES (1, 1, ?, 7, 1, 1)",
                "企".repeat(50));
        jdbcTemplate.update("INSERT INTO project (id, org_id, type_id, title, creator_id) VALUES (1, 1, 1, '历史企划', 1)");

        authRequest(token).body(Map.of("name", "新名称")).put("/orgadmin/project-types/1")
                .then().statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()));

        assertThat(jdbcTemplate.queryForMap("SELECT name, priority FROM project_type WHERE id = 1"))
                .containsEntry("name", "新名称").containsEntry("priority", 7);
        assertThat(jdbcTemplate.queryForObject("SELECT type_id FROM project WHERE id = 1", Long.class)).isEqualTo(1L);
    }
    // ========== 成功路径 ==========

    /**
     * 分页查询企划类型列表成功
     */
    @Test
    void shouldListProjectTypesSuccessfully() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");

        Response response = authRequest(token)
                .get("/orgadmin/project-types?pageNum=1&pageSize=10");

        response.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.list", notNullValue())
                .body("data.total", notNullValue());
    }

    /**
     * 列表返回企划类型引用数，供前端禁用有引用时的删除
     */
    @Test
    void shouldListProjectTypesWithRefCount() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");
        jdbcTemplate.update("INSERT INTO `project_type` (id, org_id, name, status, creator_id) VALUES (?, ?, ?, ?, ?)",
                1L, 1L, "在用类型", 1, 1L);
        jdbcTemplate.update("INSERT INTO `project_type` (id, org_id, name, status, creator_id) VALUES (?, ?, ?, ?, ?)",
                2L, 1L, "空闲类型", 1, 1L);
        jdbcTemplate.update("INSERT INTO `project` (id, org_id, type_id, title, creator_id) VALUES (?, ?, ?, ?, ?)",
                1L, 1L, 1L, "企划A", 1L);
        jdbcTemplate.update("INSERT INTO `project` (id, org_id, type_id, title, creator_id) VALUES (?, ?, ?, ?, ?)",
                2L, 1L, 1L, "企划B", 1L);

        authRequest(token).get("/orgadmin/project-types?pageNum=1&pageSize=10")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.list.find { it.id == '1' }.refCount", equalTo(2))
                .body("data.list.find { it.id == '2' }.refCount", equalTo(0));
    }

    /**
     * 创建企划类型成功
     */
    @Test
    void shouldCreateProjectTypeSuccessfully() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");

        Response response = authRequest(token)
                .body(Map.of("name", "测试企划类型"))
                .post("/orgadmin/project-types");

        response.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));
    }

    /**
     * 修改企划类型名称成功，并自动去除首尾空格
     */
    @Test
    void shouldUpdateProjectTypeSuccessfully() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");
        jdbcTemplate.update("INSERT INTO `project_type` (id, org_id, name, status, creator_id) VALUES (?, ?, ?, ?, ?)",
                1L, 1L, "旧名称", 1, 1L);

        authRequest(token).body(Map.of("name", "  新名称  "))
                .put("/orgadmin/project-types/1")
                .then().statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()));

        assertThat(jdbcTemplate.queryForObject("SELECT name FROM project_type WHERE id = 1", String.class))
                .isEqualTo("新名称");
    }

    /**
     * 修改企划类型为组织内重复名称失败
     */
    @Test
    void shouldFailUpdateProjectTypeWithDuplicateName() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");
        jdbcTemplate.update("INSERT INTO `project_type` (id, org_id, name, status, creator_id) VALUES (?, ?, ?, ?, ?)",
                1L, 1L, "类型一", 1, 1L);
        jdbcTemplate.update("INSERT INTO `project_type` (id, org_id, name, status, creator_id) VALUES (?, ?, ?, ?, ?)",
                2L, 1L, "类型二", 1, 1L);

        authRequest(token).body(Map.of("name", "类型二"))
                .put("/orgadmin/project-types/1")
                .then().statusCode(200).body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    /**
     * 删除未被引用的企划类型成功
     */
    @Test
    void shouldDeleteUnusedProjectTypeSuccessfully() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");
        jdbcTemplate.update("INSERT INTO `project_type` (id, org_id, name, status, creator_id) VALUES (?, ?, ?, ?, ?)",
                1L, 1L, "待删除", 1, 1L);

        authRequest(token).delete("/orgadmin/project-types/1")
                .then().statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()));

        assertThat(jdbcTemplate.queryForObject("SELECT deleted_at FROM project_type WHERE id = 1", LocalDateTime.class))
                .isNotNull();
    }

    /**
     * 删除已被企划引用的类型失败
     */
    @Test
    void shouldFailDeleteProjectTypeWhenReferenced() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");
        jdbcTemplate.update("INSERT INTO `project_type` (id, org_id, name, status, creator_id) VALUES (?, ?, ?, ?, ?)",
                1L, 1L, "在用类型", 1, 1L);
        jdbcTemplate.update("INSERT INTO `project` (id, org_id, type_id, title, creator_id) VALUES (?, ?, ?, ?, ?)",
                1L, 1L, 1L, "企划", 1L);

        authRequest(token).delete("/orgadmin/project-types/1")
                .then().statusCode(200).body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    /**
     * 未认证修改企划类型失败
     */
    @Test
    void shouldFailUpdateProjectTypeWithoutAuth() {
        request().body(Map.of("name", "新名称"))
                .put("/orgadmin/project-types/1")
                .then().statusCode(200).body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));
    }

    /**
     * 未认证删除企划类型失败
     */
    @Test
    void shouldFailDeleteProjectTypeWithoutAuth() {
        request().delete("/orgadmin/project-types/1")
                .then().statusCode(200).body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));
    }

    /**
     * 修改企划类型名称为空时应失败
     */
    @Test
    void shouldFailUpdateProjectTypeWithEmptyName() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");

        authRequest(token).body(Map.of("name", ""))
                .put("/orgadmin/project-types/1")
                .then().statusCode(200).body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    /**
     * 启用企划类型成功
     */
    @Test
    void shouldEnableProjectTypeSuccessfully() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");

        jdbcTemplate.update(
                "INSERT INTO `project_type` (id, org_id, name, status, creator_id, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, ?, NOW(), NOW())",
                1L, 1L, "测试企划类型", 0, 1L
        );

        Response response = authRequest(token)
                .body(Map.of("status", "ENABLED"))
                .patch("/orgadmin/project-types/1/status");

        response.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));
    }

    /**
     * 禁用企划类型成功
     */
    @Test
    void shouldDisableProjectTypeSuccessfully() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");

        jdbcTemplate.update(
                "INSERT INTO `project_type` (id, org_id, name, status, creator_id, created_at, updated_at) " +
                        "VALUES (?, ?, ?, ?, ?, NOW(), NOW())",
                1L, 1L, "测试企划类型", 1, 1L
        );

        Response response = authRequest(token)
                .body(Map.of("status", "DISABLED"))
                .patch("/orgadmin/project-types/1/status");

        response.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));
    }

    // ========== 认证失败 ==========

    /**
     * 未认证查询企划类型列表失败
     */
    @Test
    void shouldFailListProjectTypesWithoutAuth() {
        Response response = request()
                .get("/orgadmin/project-types?pageNum=1&pageSize=10");

        response.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));
    }

    /**
     * 未认证创建企划类型失败
     */
    @Test
    void shouldFailCreateProjectTypeWithoutAuth() {
        Response response = request()
                .body(Map.of("name", "test"))
                .post("/orgadmin/project-types");

        response.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));
    }

    /**
     * 未认证修改企划类型状态失败
     */
    @Test
    void shouldFailChangeProjectTypeStatusWithoutAuth() {
        Response response = request()
                .body(Map.of("status", "ENABLED"))
                .patch("/orgadmin/project-types/1/status");

        response.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));
    }

    // ========== 参数校验失败 ==========

    /**
     * 创建企划类型时名称为空应失败
     */
    @Test
    void shouldFailCreateProjectTypeWithEmptyName() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");

        Response response = authRequest(token)
                .body(Map.of("name", ""))
                .post("/orgadmin/project-types");

        response.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    /**
     * 创建企划类型时名称超长应失败
     */
    @Test
    void shouldFailCreateProjectTypeWithNameTooLong() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");

        String longName = "企".repeat(21);
        Response response = authRequest(token)
                .body(Map.of("name", longName))
                .post("/orgadmin/project-types");

        response.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM project_type", Integer.class)).isZero();
    }

    /**
     * 修改企划类型状态时status为空应失败
     */
    @Test
    void shouldFailChangeProjectTypeStatusWithEmptyStatus() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");

        Response response = authRequest(token)
                .body(Map.of("status", ""))
                .patch("/orgadmin/project-types/1/status");

        response.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    // ========== 业务规则失败 ==========

    /**
     * 修改不存在的企划类型状态应失败
     */
    @Test
    void shouldFailChangeStatusForNonExistentProjectType() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");

        Response response = authRequest(token)
                .body(Map.of("status", "ENABLED"))
                .patch("/orgadmin/project-types/99999/status");

        response.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.DATA_NOT_EXIT.getCode()));
    }

    // ========== 边界条件 ==========

    /**
     * 查询企划类型列表时分页边界测试
     */
    @Test
    void shouldListProjectTypesWithPaginationBoundaries() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");

        Response response = authRequest(token)
                .get("/orgadmin/project-types?pageNum=0&pageSize=10");

        response.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    /**
     * 查询企划类型列表时pageSize超过上限应失败
     */
    @Test
    void shouldListProjectTypesWithPageSizeExceedingMax() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");

        Response response = authRequest(token)
                .get("/orgadmin/project-types?pageNum=1&pageSize=101");

        response.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    /**
     * 查询企划类型列表时关键词筛选测试
     */
    @Test
    void shouldListProjectTypesWithKeywordFilter() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");

        Response response = authRequest(token)
                .get("/orgadmin/project-types?pageNum=1&pageSize=10&keyword=测试");

        response.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));
    }

    /**
     * 查询企划类型列表时空数据应返回空列表
     */
    @Test
    void shouldListProjectTypesWithEmptyResult() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");

        Response response = authRequest(token)
                .get("/orgadmin/project-types?pageNum=1&pageSize=10");

        response.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.list", hasSize(0))
                .body("data.total", equalTo(0));
    }

    // ========== 权限检查 ==========

    /**
     * Token无效查询企划类型列表失败
     */
    @Test
    void shouldFailListProjectTypesWithInvalidToken() {
        Response response = authRequest("invalid-token")
                .get("/orgadmin/project-types?pageNum=1&pageSize=10");

        response.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));
    }

    /**
     * 未授权角色查询企划类型列表应失败
     */
    @Test
    void shouldFailListProjectTypesWithoutAdminRole() {
        createUserWithOrganization(1L, "regular", "123456", "regular@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("regular", "123456");

        Response response = authRequest(token)
                .get("/orgadmin/project-types?pageNum=1&pageSize=10");

        response.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));
    }
}
