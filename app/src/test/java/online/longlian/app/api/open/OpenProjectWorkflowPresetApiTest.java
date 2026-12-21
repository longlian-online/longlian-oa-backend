package online.longlian.app.api.open;

import io.restassured.response.Response;
import online.longlian.app.common.result.ResultCode;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;

class OpenProjectWorkflowPresetApiTest extends OpenApiFoundationApiTestSupport {

    private static final long ORG_ID = 71000L;
    private static final long LEADER_ID = 71001L;
    private static final long OWNER_ID = 71002L;
    private static final long MEMBER_A_ID = 71003L;

    private String createApiKey(long userId, String username, long memberId, String orgRole) {
        createTestUser(userId, username, "123456", username + "@example.com");
        createOrganizationMember(memberId, ORG_ID, userId, orgRole);
        useRequestOrg(ORG_ID);
        String token = loginAs(username, "123456");
        Response response = authRequest(token)
                .body(Map.of("name", "preset-key"))
                .post("/app/openapi-keys");
        return response.jsonPath().getString("data.key");
    }

    @Test
    void shouldUpdateAndGetWorkflowPresetIdempotentlyAndSupportPlanningOverride() {
        createOrganization(ORG_ID, "开放预设组织");
        String leaderKey = createApiKey(LEADER_ID, "open_preset_leader", 72001L, "ORG_USER");
        String ownerKey = createApiKey(OWNER_ID, "open_preset_owner", 72002L, "ORG_OWNER");
        String memberKey = createApiKey(MEMBER_A_ID, "open_preset_a", 72003L, "ORG_USER");
        jdbcTemplate.update("UPDATE `user` SET nickname = '小a' WHERE id = ?", MEMBER_A_ID);

        jdbcTemplate.update(
                "INSERT INTO `project_type` (id, org_id, name, priority, status, creator_id) VALUES (?, ?, '漫画', 0, 1, ?)",
                73001L, ORG_ID, OWNER_ID);
        jdbcTemplate.update(
                "INSERT INTO `project` (id, org_id, type_id, title, status, resource_status, creator_id, leader_id) "
                        + "VALUES (?, ?, 73001, '开放企划', 1, 1, ?, ?)",
                74001L, ORG_ID, LEADER_ID, LEADER_ID);
        jdbcTemplate.update(
                "INSERT INTO `base_task` (id, org_id, name, meta_schema, status, creator_id) VALUES (?, ?, '翻译', '[]', 1, ?)",
                75001L, ORG_ID, OWNER_ID);
        jdbcTemplate.update(
                "INSERT INTO `base_task` (id, org_id, name, meta_schema, status, creator_id) VALUES (?, ?, '嵌字', '[]', 1, ?)",
                75002L, ORG_ID, OWNER_ID);
        jdbcTemplate.update(
                "INSERT INTO `task_template` (id, org_id, name, description, status, scope, ref_count, creator_id) "
                        + "VALUES (?, ?, '开放标准流程', '', 1, 2, 0, ?)",
                76001L, ORG_ID, OWNER_ID);

        Map<String, Object> body = Map.of(
                "defaultTaskTemplateId", "76001",
                "assignees", List.of(
                        Map.of("baseTaskId", "75001", "userId", Long.toString(MEMBER_A_ID)),
                        Map.of("baseTaskId", "75002", "userId", Long.toString(MEMBER_A_ID))));
        String idemKey = UUID.randomUUID().toString();

        // 企划负责人本人写成功，且相同幂等键重放成功
        given().header("X-Api-Key", leaderKey)
                .header("X-Idempotency-Key", idemKey)
                .contentType("application/json")
                .body(body)
                .put("/open/v1/projects/74001/workflow-preset")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data", nullValue());

        given().header("X-Api-Key", leaderKey)
                .header("X-Idempotency-Key", idemKey)
                .contentType("application/json")
                .body(body)
                .put("/open/v1/projects/74001/workflow-preset")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data", nullValue());

        // 组织所有者具备企划代管权限：非企划负责人也可在开放面读写默认流程预设
        given().header("X-Api-Key", ownerKey)
                .get("/open/v1/projects/74001/workflow-preset")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.defaultTaskTemplateId", equalTo("76001"))
                .body("data.assignees", hasSize(2));

        given().header("X-Api-Key", ownerKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType("application/json")
                .body(body)
                .put("/open/v1/projects/74001/workflow-preset")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        // 普通成员既非负责人又无企划代管权限：读写均被拒绝
        given().header("X-Api-Key", memberKey)
                .get("/open/v1/projects/74001/workflow-preset")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));

        given().header("X-Api-Key", memberKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType("application/json")
                .body(body)
                .put("/open/v1/projects/74001/workflow-preset")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));

        // 禁用模板与「嵌字」任务后，GET 按未设置过滤返回
        jdbcTemplate.update("UPDATE `task_template` SET status = 0 WHERE id = 76001");
        jdbcTemplate.update("UPDATE `base_task` SET status = 0 WHERE id = 75002");

        given().header("X-Api-Key", leaderKey)
                .get("/open/v1/projects/74001/workflow-preset")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.defaultTaskTemplateId", nullValue())
                .body("data.defaultTaskTemplateName", nullValue())
                .body("data.assignees", hasSize(1))
                .body("data.assignees[0].baseTaskId", equalTo("75001"))
                .body("data.assignees[0].userId", equalTo(Long.toString(MEMBER_A_ID)))
                .body("data.assignees[0].nickname", equalTo("小a"));
    }
}
