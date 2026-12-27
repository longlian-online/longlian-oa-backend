package online.longlian.app.api.open;

import io.restassured.http.ContentType;
import io.restassured.response.Response;
import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.result.ResultCode;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;

/**
 * 开放面「企划代管（org:planning-override）」端到端权限矩阵验证：
 * 覆盖身份自省 hasPlanningOverride、企划列表/详情 canManage、工坊阻塞 scope=MINE/ORG 与 canViewOrg/mine、
 * 具备企划代管角色的普通成员全链路代管企划/项目/任务流/任务、仅有其他管理权限（无企划代管）的管理员被拒绝、
 * 执行人本人边界（提交/草稿）保持不变，以及收回角色权限后的实时失效。
 */
class OpenPlanningOverrideApiTest extends BaseApiTest {

    private static final long ORG_ID = 91000L;
    private static final long OWNER_ID = 91001L;
    private static final long LEADER_ID = 91002L;
    private static final long OVERRIDE_USER_ID = 91003L;
    private static final long OTHER_ADMIN_ID = 91004L;
    private static final long WORKER_ID = 91005L;

    private String createApiKey(long userId, String username, long memberId, String orgRole) {
        createTestUser(userId, username, "123456", username + "@example.com");
        createOrganizationMember(memberId, ORG_ID, userId, orgRole);
        useRequestOrg(ORG_ID);
        String token = loginAs(username, "123456");
        Response response = authRequest(token)
                .body(Map.of("name", "override-test-key"))
                .post("/app/openapi-keys");
        response.then().statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()));
        return response.jsonPath().getString("data.key");
    }

    private String uploadLocalPng(String apiKey, String bizType) throws Exception {
        ByteArrayOutputStream pngOut = new ByteArrayOutputStream();
        ImageIO.write(new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", pngOut);
        byte[] pngBytes = pngOut.toByteArray();
        Response uploadResp = given()
                .header("X-Api-Key", apiKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of(
                        "fileName", bizType + ".png",
                        "fileExt", "png",
                        "fileSize", pngBytes.length,
                        "fileMime", "image/png",
                        "bizType", bizType))
                .post("/open/v1/files");
        uploadResp.then().statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()));
        String fileId = uploadResp.jsonPath().getString("data.fileId");
        String uploadUrl = uploadResp.jsonPath().getString("data.uploadUrl");
        URI uri = URI.create(uploadUrl);
        given().urlEncodingEnabled(false)
                .contentType("image/png")
                .body(pngBytes)
                .put(uri.getRawPath() + "?" + uri.getRawQuery())
                .then()
                .statusCode(200);
        return fileId;
    }

    @Test
    void shouldSupportPlanningOverrideAcrossAwarenessBlockersOperationsAndLiveRevocation() throws Exception {
        createOrganization(ORG_ID, "企划代管测试组织");
        String ownerKey = createApiKey(OWNER_ID, "open_po_owner", 92001L, "ORG_OWNER");
        String leaderKey = createApiKey(LEADER_ID, "open_po_leader", 92002L, "ORG_USER");
        String overrideKey = createApiKey(OVERRIDE_USER_ID, "open_po_delegate", 92003L, "ORG_USER");
        String otherAdminKey = createApiKey(OTHER_ADMIN_ID, "open_po_files_admin", 92004L, "ORG_USER");
        String workerKey = createApiKey(WORKER_ID, "open_po_worker", 92005L, "ORG_USER");

        // 角色 93001 仅含 org:planning-override（授予 OVERRIDE_USER_ID）；角色 93002 仅含 org:files（授予 OTHER_ADMIN_ID）
        jdbcTemplate.update(
                "INSERT INTO `org_role` (id, org_id, name, description) VALUES "
                        + "(93001, ?, '企划代管员', '跨企划代管'), (93002, ?, '文件管理员', '仅文件管理')",
                ORG_ID, ORG_ID);
        jdbcTemplate.update(
                "INSERT INTO `org_role_permission` (id, org_id, role_id, permission_code) VALUES "
                        + "(93101, ?, 93001, 'org:planning-override'), (93102, ?, 93002, 'org:files')",
                ORG_ID, ORG_ID);
        jdbcTemplate.update(
                "INSERT INTO `org_member_role` (id, org_id, member_id, role_id) VALUES "
                        + "(93201, ?, 92003, 93001), (93202, ?, 92004, 93002)",
                ORG_ID, ORG_ID);

        jdbcTemplate.update(
                "INSERT INTO `project_type` (id, org_id, name, priority, status, creator_id) VALUES (94001, ?, '漫画', 10, 1, ?)",
                ORG_ID, OWNER_ID);
        String textMeta = "[{\"key\":\"note\",\"label\":\"备注\",\"type\":\"text\",\"required\":true,\"options\":[]}]";
        jdbcTemplate.update(
                "INSERT INTO `base_task` (id, org_id, name, description, meta_schema, status, creator_id) "
                        + "VALUES (94101, ?, '翻译', '初译', ?, 1, ?), (94102, ?, '校对', '终校', ?, 1, ?), "
                        + "(94103, ?, '图源', '', '[]', 1, ?), (94104, ?, '嵌字', '', '[]', 1, ?), "
                        + "(94105, ?, '审核', '', '[]', 1, ?)",
                ORG_ID, textMeta, OWNER_ID, ORG_ID, textMeta, OWNER_ID,
                ORG_ID, OWNER_ID, ORG_ID, OWNER_ID, ORG_ID, OWNER_ID);
        jdbcTemplate.update(
                "INSERT INTO `task_template` (id, org_id, name, description, status, scope, ref_count, creator_id) "
                        + "VALUES (94201, ?, '组织标准模板', '通用', 1, 2, 0, ?)",
                ORG_ID, OWNER_ID);
        jdbcTemplate.update(
                "INSERT INTO `task_template_node` (id, task_template_id, base_task_id, sort, parallel_sort) "
                        + "VALUES (94211, 94201, 94103, 1, 1), (94212, 94201, 94101, 2, 1), "
                        + "(94213, 94201, 94102, 3, 1), (94214, 94201, 94104, 4, 1), (94215, 94201, 94105, 5, 1)");

        // 1. 身份自省：hasPlanningOverride 精确区分角色权限
        given().header("X-Api-Key", ownerKey).get("/open/v1/me").then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.hasPlanningOverride", equalTo(true));
        given().header("X-Api-Key", overrideKey).get("/open/v1/me").then()
                .body("data.hasPlanningOverride", equalTo(true));
        given().header("X-Api-Key", otherAdminKey).get("/open/v1/me").then()
                .body("data.hasPlanningOverride", equalTo(false));
        given().header("X-Api-Key", leaderKey).get("/open/v1/me").then()
                .body("data.hasPlanningOverride", equalTo(false));

        // 2. 由 leader 创建两个企划（主企划用于全链路代管，空企划用于验证代管直接删除）
        String coverId = uploadLocalPng(leaderKey, "cover");
        String projectId = given().header("X-Api-Key", leaderKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("title", "代管测试企划", "alias", "PO1", "typeId", "94001", "coverFileId", coverId))
                .post("/open/v1/projects")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .extract().jsonPath().getString("data.id");

        String emptyCoverId = uploadLocalPng(leaderKey, "cover");
        String emptyProjectId = given().header("X-Api-Key", leaderKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("title", "待代管删除空企划", "alias", "PO-EMPTY", "typeId", "94001", "coverFileId", emptyCoverId))
                .post("/open/v1/projects")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .extract().jsonPath().getString("data.id");

        // 3. 企划列表与详情 canManage 感知
        given().header("X-Api-Key", overrideKey).get("/open/v1/projects/" + projectId).then()
                .body("data.leader", equalTo(false))
                .body("data.canManage", equalTo(true));
        given().header("X-Api-Key", otherAdminKey).get("/open/v1/projects/" + projectId).then()
                .body("data.leader", equalTo(false))
                .body("data.canManage", equalTo(false));
        given().header("X-Api-Key", overrideKey).get("/open/v1/projects").then()
                .body("data.list", hasSize(2))
                .body("data.list[0].leader", equalTo(false))
                .body("data.list[0].canManage", equalTo(true));
        given().header("X-Api-Key", otherAdminKey).get("/open/v1/projects").then()
                .body("data.list", hasSize(2))
                .body("data.list[0].canManage", equalTo(false));

        // 4. 仅有其他管理权限（org:files）的管理员被拒绝代管操作与 ORG 视角巡检
        given().header("X-Api-Key", otherAdminKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("description", "无代管权修改"))
                .patch("/open/v1/projects/" + projectId)
                .then().body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));
        given().header("X-Api-Key", otherAdminKey)
                .queryParam("scope", "ORG")
                .get("/open/v1/workshop/blockers")
                .then().body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));
        given().header("X-Api-Key", otherAdminKey)
                .get("/open/v1/workshop/blockers")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.canViewOrg", equalTo(false));

        // 5. 具备 org:planning-override 的成员代管全链路：编辑企划、附件、工作流预设、新建/改名/排序/删除项目、任务流编辑、分配/取消/代提交/打回/完成
        given().header("X-Api-Key", overrideKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("description", "代管编辑简介"))
                .patch("/open/v1/projects/" + projectId)
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()));

        given().header("X-Api-Key", overrideKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("title", "代管测试企划V2", "alias", "PO2", "description", "全量代管", "tags", List.of()))
                .put("/open/v1/projects/" + projectId)
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()));

        String attFileId = uploadLocalPng(overrideKey, "project_attachment");
        String attId = given().header("X-Api-Key", overrideKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("fileId", attFileId))
                .post("/open/v1/projects/" + projectId + "/attachments")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .extract().jsonPath().getString("data.id");
        given().header("X-Api-Key", overrideKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .delete("/open/v1/projects/" + projectId + "/attachments/" + attId)
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()));

        given().header("X-Api-Key", overrideKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("defaultTaskTemplateId", "94201",
                        "assignees", List.of(Map.of("baseTaskId", "94101", "userId", Long.toString(WORKER_ID)))))
                .put("/open/v1/projects/" + projectId + "/workflow-preset")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()));
        given().header("X-Api-Key", overrideKey)
                .get("/open/v1/projects/" + projectId + "/workflow-preset")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.defaultTaskTemplateId", equalTo("94201"));

        Response item1Resp = given().header("X-Api-Key", overrideKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("title", "第1话", "taskTemplateId", "94201",
                        "nodes", List.of(Map.of("baseTaskId", "94101", "sort", 1, "parallelSort", 1, "name", "翻译"))))
                .post("/open/v1/projects/" + projectId + "/items");
        item1Resp.then().body("code", equalTo(ResultCode.SUCCESS.getCode()));
        String item1Id = item1Resp.jsonPath().getString("data.id");
        String node1Id = item1Resp.jsonPath().getString("data.nodes[0].nodeId");
        String task1Id = item1Resp.jsonPath().getString("data.nodes[0].taskInstanceId");

        // 客户端按组织模板创建章节时会原样回传节点，包含 baseTaskName 和 baseTaskStatus。
        List<Map<String, Object>> templateNodes = given().header("X-Api-Key", overrideKey)
                .get("/open/v1/task-templates")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .extract().jsonPath().getList("data.find { it.id == '94201' }.nodes");
        Map<String, Object> chapter = Map.of("title", "第20.3话", "taskTemplateId", "94201", "nodes", templateNodes);
        given().header("X-Api-Key", otherAdminKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON).body(chapter)
                .post("/open/v1/projects/" + projectId + "/items")
                .then().body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));
        Response item2Resp = given().header("X-Api-Key", overrideKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON).body(chapter)
                .post("/open/v1/projects/" + projectId + "/items");
        item2Resp.then().body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.nodes.name", equalTo(List.of("图源", "翻译", "校对", "嵌字", "审核")))
                .body("data.nodes.sort", equalTo(List.of(1, 2, 3, 4, 5)));
        String item2Id = item2Resp.jsonPath().getString("data.id");

        // 代管改项目名、查排序、重排、编辑任务流
        given().header("X-Api-Key", overrideKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("title", "第1话（代管）"))
                .put("/open/v1/projects/" + projectId + "/items/" + item1Id)
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()));
        given().header("X-Api-Key", overrideKey)
                .get("/open/v1/projects/" + projectId + "/items/order")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data", hasSize(2));
        given().header("X-Api-Key", overrideKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("expectedItemIds", List.of(item1Id, item2Id), "itemIds", List.of(item2Id, item1Id)))
                .put("/open/v1/projects/" + projectId + "/items/order")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()));
        given().header("X-Api-Key", overrideKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("nodes", List.of(
                        Map.of("nodeId", node1Id, "revision", 0, "baseTaskId", "94101", "sort", 1, "parallelSort", 1, "name", "翻译"),
                        Map.of("baseTaskId", "94102", "sort", 2, "parallelSort", 1, "name", "校对"))))
                .put("/open/v1/items/" + item1Id + "/flow")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()));

        // 工坊阻塞巡检：代管员默认 MINE 返回 0 条，传 scope=ORG 返回全组织阻塞且 mine=false
        given().header("X-Api-Key", overrideKey)
                .get("/open/v1/workshop/blockers")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.canViewOrg", equalTo(true))
                .body("data.total", equalTo(0));
        given().header("X-Api-Key", overrideKey)
                .queryParam("scope", "ORG")
                .get("/open/v1/workshop/blockers")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.canViewOrg", equalTo(true))
                .body("data.total", equalTo(1))
                .body("data.list[0].projectId", equalTo(projectId))
                .body("data.list[0].mine", equalTo(false));

        // 代管删除无提交项目 & 空企划
        given().header("X-Api-Key", overrideKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .delete("/open/v1/projects/" + projectId + "/items/" + item2Id)
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()));
        given().header("X-Api-Key", overrideKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .delete("/open/v1/projects/" + emptyProjectId)
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()));

        // 代管分配任务给 worker；验证本人边界（代管员不能代替 worker 提交或读草稿）
        long rev1 = jdbcTemplate.queryForObject("SELECT revision FROM task_instance WHERE id = ?", Long.class, Long.parseLong(task1Id));
        given().header("X-Api-Key", overrideKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("assigneeId", Long.toString(WORKER_ID), "expectedRevision", rev1))
                .post("/open/v1/tasks/" + task1Id + "/assign")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()));

        given().header("X-Api-Key", overrideKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("values", Map.of("note", "越权提交")))
                .post("/open/v1/tasks/" + task1Id + "/submit")
                .then().body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));
        given().header("X-Api-Key", overrideKey)
                .get("/open/v1/tasks/" + task1Id + "/draft")
                .then().body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));

        // 代管取消他人接取 -> 代提交 -> 跨阶段打回 -> worker 重提 -> 代管补完阶段2 -> 代管标记完成 -> 删除申请 & 转移负责人
        long revAfterAssign = jdbcTemplate.queryForObject("SELECT revision FROM task_instance WHERE id = ?", Long.class, Long.parseLong(task1Id));
        given().header("X-Api-Key", overrideKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("expectedRevision", revAfterAssign))
                .post("/open/v1/tasks/" + task1Id + "/abandon")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()));

        long revAfterAbandon = jdbcTemplate.queryForObject("SELECT revision FROM task_instance WHERE id = ?", Long.class, Long.parseLong(task1Id));
        given().header("X-Api-Key", overrideKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of(
                        "assigneeId", Long.toString(WORKER_ID),
                        "submittedAt", "2026-01-01 12:00:00",
                        "expectedRevision", revAfterAbandon,
                        "values", Map.of("note", "代提交译稿")))
                .post("/open/v1/tasks/" + task1Id + "/proxy-submit")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.versionNo", equalTo(1));

        long revAfterProxy = jdbcTemplate.queryForObject("SELECT revision FROM task_instance WHERE id = ?", Long.class, Long.parseLong(task1Id));
        given().header("X-Api-Key", overrideKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("expectedRevision", revAfterProxy, "reviewComment", "代管质检打回"))
                .post("/open/v1/tasks/" + task1Id + "/reject")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()));

        given().header("X-Api-Key", workerKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("values", Map.of("note", "修正后译稿")))
                .post("/open/v1/tasks/" + task1Id + "/submit")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()));

        // 查找阶段2任务实例并由代管员代提交，然后标记项目完成
        String task2Id = given().header("X-Api-Key", overrideKey)
                .get("/open/v1/items/" + item1Id + "/flow")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .extract().jsonPath().getString("data.nodes[1].taskInstanceId");
        given().header("X-Api-Key", overrideKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of(
                        "assigneeId", Long.toString(WORKER_ID),
                        "submittedAt", "2026-01-02 12:00:00",
                        "expectedRevision", 0,
                        "values", Map.of("note", "代提交校对")))
                .post("/open/v1/tasks/" + task2Id + "/proxy-submit")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()));

        given().header("X-Api-Key", overrideKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .post("/open/v1/projects/" + projectId + "/items/" + item1Id + "/complete")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()));

        given().header("X-Api-Key", overrideKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("reason", "代管申请删除项目"))
                .post("/open/v1/projects/" + projectId + "/items/" + item1Id + "/deletion-requests")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()));

        given().header("X-Api-Key", overrideKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("reason", "代管申请删除企划"))
                .post("/open/v1/projects/" + projectId + "/deletion-requests")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()));

        given().header("X-Api-Key", overrideKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("leaderId", Long.toString(WORKER_ID)))
                .put("/open/v1/projects/" + projectId + "/leader")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()));

        // 6. 实时权限回收：移除代管角色绑定后，同一把密钥立即失去企划代管能力
        jdbcTemplate.update("DELETE FROM `org_member_role` WHERE id = 93201");

        given().header("X-Api-Key", overrideKey).get("/open/v1/me").then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.hasPlanningOverride", equalTo(false));
        given().header("X-Api-Key", overrideKey).get("/open/v1/projects/" + projectId).then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.canManage", equalTo(false));
        given().header("X-Api-Key", overrideKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("description", "权限回收后尝试编辑"))
                .patch("/open/v1/projects/" + projectId)
                .then().body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()))
                .body("msg", equalTo("无权操作，仅企划负责人、维护者或具备企划代管权限的成员可编辑企划"));
        given().header("X-Api-Key", overrideKey)
                .queryParam("scope", "ORG")
                .get("/open/v1/workshop/blockers")
                .then().body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));
    }

    @Test
    void shouldIsolatePlanningOverrideStrictlyPerOrganization() {
        long orgA = 95001L;
        long orgB = 95002L;
        long dualUserId = 95101L;
        long leaderAId = 95102L;
        long leaderBId = 95103L;

        createOrganization(orgA, "代管组织A");
        createOrganization(orgB, "隔离组织B");
        createTestUser(dualUserId, "open_po_dual", "123456", "open_po_dual@example.com");
        createTestUser(leaderAId, "open_po_leader_a", "123456", "open_po_leader_a@example.com");
        createTestUser(leaderBId, "open_po_leader_b", "123456", "open_po_leader_b@example.com");

        // 同一用户 dualUser 同时加入组织 A（成员 95201，赋予企划代管角色）和组织 B（成员 95202，无代管角色）
        createOrganizationMember(95201L, orgA, dualUserId, "ORG_USER");
        createOrganizationMember(95202L, orgB, dualUserId, "ORG_USER");
        createOrganizationMember(95203L, orgA, leaderAId, "ORG_USER");
        createOrganizationMember(95204L, orgB, leaderBId, "ORG_USER");

        jdbcTemplate.update(
                "INSERT INTO `org_role` (id, org_id, name, description) VALUES (95301, ?, '组织A代管员', '仅组织A有效')",
                orgA);
        jdbcTemplate.update(
                "INSERT INTO `org_role_permission` (id, org_id, role_id, permission_code) VALUES (95311, ?, 95301, 'org:planning-override')",
                orgA);
        jdbcTemplate.update(
                "INSERT INTO `org_member_role` (id, org_id, member_id, role_id) VALUES (95321, ?, 95201, 95301)",
                orgA);

        String dualToken = loginAs("open_po_dual", "123456");
        useRequestOrg(orgA);
        String keyA = authRequest(dualToken)
                .body(Map.of("name", "org-a-key"))
                .post("/app/openapi-keys")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .extract().jsonPath().getString("data.key");
        useRequestOrg(orgB);
        String keyB = authRequest(dualToken)
                .body(Map.of("name", "org-b-key"))
                .post("/app/openapi-keys")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .extract().jsonPath().getString("data.key");

        // 分别在组织 A 与组织 B 建立他人负责的进行中企划、项目与待接取阻塞任务
        jdbcTemplate.update(
                "INSERT INTO `project_type` (id, org_id, name, priority, status, creator_id) VALUES "
                        + "(95401, ?, '漫画A', 0, 1, ?), (95402, ?, '漫画B', 0, 1, ?)",
                orgA, leaderAId, orgB, leaderBId);
        jdbcTemplate.update(
                "INSERT INTO `project` (id, org_id, type_id, title, alias, description, metadata, status, resource_status, creator_id, leader_id, created_at, updated_at) VALUES "
                        + "(95501, ?, 95401, '组织A他人企划', 'PA', 'A简介', '{\"tags\":[]}', 1, 1, ?, ?, NOW(), NOW()), "
                        + "(95502, ?, 95402, '组织B他人企划', 'PB', 'B简介', '{\"tags\":[]}', 1, 1, ?, ?, NOW(), NOW())",
                orgA, leaderAId, leaderAId, orgB, leaderBId, leaderBId);
        jdbcTemplate.update(
                "INSERT INTO `base_task` (id, org_id, name, meta_schema, status, creator_id) VALUES "
                        + "(95601, ?, '翻译A', '[]', 1, ?), (95602, ?, '翻译B', '[]', 1, ?)",
                orgA, leaderAId, orgB, leaderBId);
        jdbcTemplate.update(
                "INSERT INTO `item` (id, project_id, title, sort, task_template_id, creator_id, status, created_at, updated_at) VALUES "
                        + "(95701, 95501, 'A第1话', 1, 0, ?, 1, NOW(), NOW()), "
                        + "(95702, 95502, 'B第1话', 1, 0, ?, 1, NOW(), NOW())",
                leaderAId, leaderBId);
        jdbcTemplate.update(
                "INSERT INTO `item_task_flow` (id, item_id, project_id, task_template_id, name) VALUES "
                        + "(95711, 95701, 95501, 0, 'A流程'), (95712, 95702, 95502, 0, 'B流程')");
        jdbcTemplate.update(
                "INSERT INTO `item_task_node` (id, item_task_flow_id, item_id, project_id, base_task_id, name, meta_schema, sort, parallel_sort) VALUES "
                        + "(95721, 95711, 95701, 95501, 95601, '翻译A', '[]', 1, 1), "
                        + "(95722, 95712, 95702, 95502, 95602, '翻译B', '[]', 1, 1)");
        jdbcTemplate.update(
                "INSERT INTO `task_instance` (id, project_id, item_id, item_task_node_id, task_flow_id, status, created_at, updated_at) VALUES "
                        + "(95731, 95501, 95701, 95721, 95711, 1, NOW(), NOW()), "
                        + "(95732, 95502, 95702, 95722, 95712, 1, NOW(), NOW())");

        // 身份自省与企划管理权严格按密钥绑定组织判定
        given().header("X-Api-Key", keyA).get("/open/v1/me").then()
                .body("data.orgId", equalTo(Long.toString(orgA)))
                .body("data.hasPlanningOverride", equalTo(true));
        given().header("X-Api-Key", keyB).get("/open/v1/me").then()
                .body("data.orgId", equalTo(Long.toString(orgB)))
                .body("data.hasPlanningOverride", equalTo(false));
        given().header("X-Api-Key", keyA).get("/open/v1/projects/95501").then()
                .body("data.canManage", equalTo(true));
        given().header("X-Api-Key", keyB).get("/open/v1/projects/95502").then()
                .body("data.canManage", equalTo(false));

        // 1. A 的 Key 编辑 A 的其他企划 -> 成功
        given().header("X-Api-Key", keyA)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("description", "A代管更新"))
                .patch("/open/v1/projects/95501")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()));

        // 2. A 的 Key 编辑 B 的企划 -> DATA_NOT_EXIT (6)，不泄露跨组织存在性
        given().header("X-Api-Key", keyA)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("description", "跨组织越权"))
                .patch("/open/v1/projects/95502")
                .then().body("code", equalTo(ResultCode.DATA_NOT_EXIT.getCode()));

        // 3. B 的 Key 编辑 B 的其他企划 -> UNAUTHORIZED_OPERATION (3)（A 的代管权限不会泄露到 B）
        given().header("X-Api-Key", keyB)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("description", "B无代管越权"))
                .patch("/open/v1/projects/95502")
                .then().body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));

        // 4. A 的 Key 查询 scope=ORG -> 仅返回组织 A 的阻塞企划，不含组织 B
        given().header("X-Api-Key", keyA)
                .queryParam("scope", "ORG")
                .get("/open/v1/workshop/blockers")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.canViewOrg", equalTo(true))
                .body("data.total", equalTo(1))
                .body("data.list", hasSize(1))
                .body("data.list[0].projectId", equalTo("95501"))
                .body("data.list[0].mine", equalTo(false));

        // 5. B 的 Key 查询 scope=ORG -> UNAUTHORIZED_OPERATION (3)
        given().header("X-Api-Key", keyB)
                .queryParam("scope", "ORG")
                .get("/open/v1/workshop/blockers")
                .then().body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));

        // 6. A 的 Key 伪造携带 B 的 X-Org-Id -> 组织上下文仍严格锁定在 A
        given().header("X-Api-Key", keyA)
                .header("X-Org-Id", Long.toString(orgB))
                .get("/open/v1/me")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.orgId", equalTo(Long.toString(orgA)))
                .body("data.hasPlanningOverride", equalTo(true));
        given().header("X-Api-Key", keyA)
                .header("X-Org-Id", Long.toString(orgB))
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("description", "伪造头跨组织编辑"))
                .patch("/open/v1/projects/95502")
                .then().body("code", equalTo(ResultCode.DATA_NOT_EXIT.getCode()));
        given().header("X-Api-Key", keyA)
                .header("X-Org-Id", Long.toString(orgB))
                .queryParam("scope", "ORG")
                .get("/open/v1/workshop/blockers")
                .then().body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(1))
                .body("data.list[0].projectId", equalTo("95501"));
    }
}
