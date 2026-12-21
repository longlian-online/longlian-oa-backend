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
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;

/**
 * 开放面全闭环端到端集成测试：覆盖结构化自定义字段/标签、PUT 与 PATCH 企划编辑、
 * 彻底屏蔽个人工作流模板、项目改名/排序/流编辑/完成、任务上下游交接/打回/重置/分配/暂存、
 * 分块上传初始化、工坊阻塞与通知收件箱。
 */
class OpenEnrichedAndLifecycleApiTest extends BaseApiTest {

    private static final long ORG_ID = 81000L;
    private static final long LEADER_ID = 81001L;
    private static final long OWNER_ID = 81002L;
    private static final long WORKER_ID = 81003L;

    private String createApiKey(long userId, String username, long memberId, String orgRole) {
        createTestUser(userId, username, "123456", username + "@example.com");
        createOrganizationMember(memberId, ORG_ID, userId, orgRole);
        useRequestOrg(ORG_ID);
        String token = loginAs(username, "123456");
        Response response = authRequest(token)
                .body(Map.of("name", "lifecycle-key"))
                .post("/app/openapi-keys");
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
    void shouldSupportFullProjectItemTaskWorkshopAndNotificationOpenApiLifecycle() throws Exception {
        createOrganization(ORG_ID, "开放全闭环组织");
        String leaderKey = createApiKey(LEADER_ID, "open_lc_leader", 82001L, "ORG_USER");
        String ownerKey = createApiKey(OWNER_ID, "open_lc_owner", 82002L, "ORG_OWNER");
        String workerKey = createApiKey(WORKER_ID, "open_lc_worker", 82003L, "ORG_USER");

        jdbcTemplate.update(
                "INSERT INTO `organization_preset_field` (id, org_id, name, creator_id) VALUES (83001, ?, '原作', ?)",
                ORG_ID, OWNER_ID);
        jdbcTemplate.update(
                "INSERT INTO `organization_preset_tag` (id, org_id, name, color, priority, creator_id) "
                        + "VALUES (83002, ?, '连载', 'blue', 10, ?)",
                ORG_ID, OWNER_ID);
        jdbcTemplate.update(
                "INSERT INTO `project_type` (id, org_id, name, priority, status, creator_id) VALUES (83003, ?, '漫画', 10, 1, ?)",
                ORG_ID, OWNER_ID);
        jdbcTemplate.update(
                "INSERT INTO `project_type_custom_field` (id, org_id, type_id, preset_field_id, name, required, sort) "
                        + "VALUES (83004, ?, 83003, 83001, '原作', 1, 1)",
                ORG_ID);
        String textMeta = "[{\"key\":\"note\",\"label\":\"备注\",\"type\":\"text\",\"required\":true,\"options\":[]}]";
        jdbcTemplate.update(
                "INSERT INTO `base_task` (id, org_id, name, description, meta_schema, status, creator_id) "
                        + "VALUES (84001, ?, '翻译', '初译', ?, 1, ?), (84002, ?, '校对', '终校', ?, 1, ?)",
                ORG_ID, textMeta, OWNER_ID, ORG_ID, textMeta, OWNER_ID);

        // 同时准备一条组织通用模板(scope=2)与一条个人模板(scope=1)：开放面必须完全屏蔽个人模板
        jdbcTemplate.update(
                "INSERT INTO `task_template` (id, org_id, name, description, status, scope, ref_count, creator_id) "
                        + "VALUES (85001, ?, '组织标准模板', '通用说明', 1, 2, 0, ?), "
                        + "(85002, ?, '负责人个人模板', '不外露', 1, 1, 0, ?)",
                ORG_ID, OWNER_ID, ORG_ID, LEADER_ID);
        jdbcTemplate.update(
                "INSERT INTO `task_template_node` (id, task_template_id, base_task_id, sort, parallel_sort) "
                        + "VALUES (85011, 85001, 84001, 1, 1), (85012, 85002, 84001, 1, 1)");

        // 1. 域 A 目录发现 & 模板个人屏蔽校验
        given().header("X-Api-Key", leaderKey).get("/open/v1/preset-fields").then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data[0].name", equalTo("原作"));
        given().header("X-Api-Key", leaderKey).get("/open/v1/preset-tags").then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data[0].name", equalTo("连载"));
        given().header("X-Api-Key", leaderKey).get("/open/v1/base-tasks").then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data", hasSize(2))
                .body("data[0].submitFields[0].key", equalTo("note"));
        given().header("X-Api-Key", leaderKey).get("/open/v1/members").then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data", hasSize(3));
        given().header("X-Api-Key", leaderKey).get("/open/v1/projects/types").then()
                .body("data[0].customFields[0].name", equalTo("原作"))
                .body("data[0].customFields[0].required", equalTo(true));

        Response tplResp = given().header("X-Api-Key", leaderKey).get("/open/v1/task-templates");
        tplResp.then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data", hasSize(1))
                .body("data[0].id", equalTo("85001"))
                .body("data[0].description", equalTo("通用说明"));
        assertThat(tplResp.body().asString()).doesNotContain("85002");

        // 2. 新建结构化企划 + PUT 全量编辑 + PATCH 局部编辑 + 组织所有者越权拦截
        String coverFileId = uploadLocalPng(leaderKey, "cover");
        Response createProj = given()
                .header("X-Api-Key", leaderKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of(
                        "title", "全闭环漫画",
                        "alias", "LC1",
                        "typeId", "83003",
                        "coverFileId", coverFileId,
                        "description", "初始简介",
                        "tags", List.of(Map.of("key", "连载", "value", "周刊", "color", "blue")),
                        "customFields", List.of(Map.of("name", "原作", "value", "作者甲"))))
                .post("/open/v1/projects");
        createProj.then().body("code", equalTo(ResultCode.SUCCESS.getCode()));
        String projectId = createProj.jsonPath().getString("data.id");

        // 普通成员（无企划代管权限）尝试 PATCH 非本人负责企划，仍按未授权拒绝
        given().header("X-Api-Key", workerKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("description", "越权修改"))
                .patch("/open/v1/projects/" + projectId)
                .then()
                .body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));

        // 组织所有者具备企划代管权限，可 PATCH 非本人负责企划
        given().header("X-Api-Key", ownerKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("description", "所有者代管简介"))
                .patch("/open/v1/projects/" + projectId)
                .then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        // PATCH 仅改简介与自定义字段，原 tags 与 alias 必须完整保留
        given().header("X-Api-Key", leaderKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of(
                        "description", "局部更新后简介",
                        "customFields", List.of(Map.of("name", "原作", "value", "作者乙"))))
                .patch("/open/v1/projects/" + projectId)
                .then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        given().header("X-Api-Key", leaderKey).get("/open/v1/projects/" + projectId).then()
                .body("data.alias", equalTo("LC1"))
                .body("data.description", equalTo("局部更新后简介"))
                .body("data.tags[0].key", equalTo("连载"))
                .body("data.customFields[0].value", equalTo("作者乙"))
                .body("data.leader", equalTo(true))
                .body("data.canManage", equalTo(true));

        // PUT 全量覆盖编辑企划
        given().header("X-Api-Key", leaderKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of(
                        "title", "全闭环漫画（正式版）",
                        "alias", "LC1-PRO",
                        "description", "全量更新简介",
                        "tags", List.of(Map.of("key", "连载", "color", "green")),
                        "customFields", List.of(Map.of("name", "原作", "value", "作者丙"))))
                .put("/open/v1/projects/" + projectId)
                .then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        // 3. 绑定个人模板到 workflow-preset 或新建项目均被拒绝
        given().header("X-Api-Key", leaderKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("defaultTaskTemplateId", "85002", "assignees", List.of()))
                .put("/open/v1/projects/" + projectId + "/workflow-preset")
                .then()
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));

        // 4. 新建两阶段项目 → 修改项目标题 → 分配阶段1给组员 → 暂存并正式提交带交接备注 → 阶段2读交接备注并打回 → 重提 → 标记项目完成
        Response createItem = given()
                .header("X-Api-Key", leaderKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of(
                        "title", "第1话",
                        "taskTemplateId", "85001",
                        "nodes", List.of(
                                Map.of("baseTaskId", "84001", "sort", 1, "parallelSort", 1, "name", "翻译"),
                                Map.of("baseTaskId", "84002", "sort", 2, "parallelSort", 1, "name", "校对"))))
                .post("/open/v1/projects/" + projectId + "/items");
        createItem.then().body("code", equalTo(ResultCode.SUCCESS.getCode()));
        String itemId = createItem.jsonPath().getString("data.id");
        String stage1InstId = createItem.jsonPath().getString("data.nodes[0].taskInstanceId");
        String stage2InstId = createItem.jsonPath().getString("data.nodes[1].taskInstanceId");

        // 修改项目标题 + 查询排序
        given().header("X-Api-Key", leaderKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("title", "第1话（精修）"))
                .put("/open/v1/projects/" + projectId + "/items/" + itemId)
                .then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        given().header("X-Api-Key", leaderKey)
                .get("/open/v1/projects/" + projectId + "/items/order")
                .then()
                .body("data[0].title", equalTo("第1话（精修）"));

        // 负责人分配阶段1给 worker，阶段2由负责人自己接取
        given().header("X-Api-Key", leaderKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("assigneeId", Long.toString(WORKER_ID), "expectedRevision", 0))
                .post("/open/v1/tasks/" + stage1InstId + "/assign")
                .then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.autoJoinedProject", equalTo(true));

        given().header("X-Api-Key", leaderKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .post("/open/v1/tasks/" + stage2InstId + "/claim")
                .then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        // 工坊阻塞追踪：负责人默认 MINE 可看到阶段1阻塞；所有者默认 MINE 看不到，切 ORG 可看到全组织阻塞且 mine=false
        given().header("X-Api-Key", leaderKey)
                .get("/open/v1/workshop/blockers")
                .then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.canViewOrg", equalTo(false))
                .body("data.summary.claimedStaleItemCount", equalTo(1))
                .body("data.list[0].mine", equalTo(true));

        given().header("X-Api-Key", ownerKey)
                .get("/open/v1/workshop/blockers")
                .then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.canViewOrg", equalTo(true))
                .body("data.total", equalTo(0));

        given().header("X-Api-Key", ownerKey)
                .queryParam("scope", "ORG")
                .get("/open/v1/workshop/blockers")
                .then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.canViewOrg", equalTo(true))
                .body("data.total", equalTo(1))
                .body("data.summary.claimedStaleItemCount", equalTo(1))
                .body("data.list[0].mine", equalTo(false));

        given().header("X-Api-Key", workerKey)
                .queryParam("scope", "ORG")
                .get("/open/v1/workshop/blockers")
                .then()
                .body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));

        // worker 保存草稿 → 读取草稿 → 提交草稿
        given().header("X-Api-Key", workerKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("values", Map.of("note", "第一版译稿"), "handoverNote", "专有名词见页注"))
                .put("/open/v1/tasks/" + stage1InstId + "/draft")
                .then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        given().header("X-Api-Key", workerKey)
                .get("/open/v1/tasks/" + stage1InstId + "/draft")
                .then()
                .body("data.values.note", equalTo("第一版译稿"))
                .body("data.handoverNote", equalTo("专有名词见页注"));

        given().header("X-Api-Key", workerKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .post("/open/v1/tasks/" + stage1InstId + "/draft/submit")
                .then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.versionNo", equalTo(1));

        // 下一阶段（阶段2接取人）查询交接备注并打回阶段1
        given().header("X-Api-Key", leaderKey)
                .get("/open/v1/tasks/" + stage2InstId + "/handover-notes")
                .then()
                .body("data", hasSize(1))
                .body("data[0].handoverNote", equalTo("专有名词见页注"));

        long revAfterSubmit = jdbcTemplate.queryForObject(
                "SELECT revision FROM task_instance WHERE id = ?", Long.class, Long.parseLong(stage1InstId));
        given().header("X-Api-Key", leaderKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("expectedRevision", revAfterSubmit, "reviewComment", "第3页漏译一句"))
                .post("/open/v1/tasks/" + stage1InstId + "/reject")
                .then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        // worker 待办显示 rejected=true，且收件箱收到打回通知并可标记已读
        given().header("X-Api-Key", workerKey)
                .get("/open/v1/my-tasks")
                .then()
                .body("data.list[0].rejected", equalTo(true));

        given().header("X-Api-Key", workerKey)
                .get("/open/v1/notifications/status")
                .then()
                .body("data.hasUnread", equalTo(true));
        given().header("X-Api-Key", workerKey)
                .get("/open/v1/notifications")
                .then()
                .body("data.unreadCount", org.hamcrest.Matchers.greaterThan(0));
        given().header("X-Api-Key", workerKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .put("/open/v1/notifications/read-all")
                .then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.readAt", notNullValue());

        // worker 重新提交阶段1，leader 提交阶段2，然后标记项目完成
        given().header("X-Api-Key", workerKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("values", Map.of("note", "第二版补齐译稿")))
                .post("/open/v1/tasks/" + stage1InstId + "/submit")
                .then()
                .body("data.versionNo", equalTo(2));

        given().header("X-Api-Key", leaderKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of("values", Map.of("note", "校对通过")))
                .post("/open/v1/tasks/" + stage2InstId + "/submit")
                .then()
                .body("data.versionNo", equalTo(1));

        given().header("X-Api-Key", leaderKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .post("/open/v1/projects/" + projectId + "/items/" + itemId + "/complete")
                .then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        // 5. 本地存储下分块上传初始化自动回退为 SINGLE 模式，且工坊企划列表可查
        given().header("X-Api-Key", leaderKey)
                .header("X-Idempotency-Key", UUID.randomUUID().toString())
                .contentType(ContentType.JSON)
                .body(Map.of(
                        "fileName", "bundle.zip",
                        "fileExt", "zip",
                        "fileSize", 1024,
                        "fileMime", "application/zip",
                        "bizType", "project_attachment"))
                .post("/open/v1/files/multipart/init")
                .then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.mode", equalTo("SINGLE"))
                .body("data.fileId", notNullValue());

        given().header("X-Api-Key", workerKey)
                .get("/open/v1/workshop/projects")
                .then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.list", hasSize(1));
    }
}
