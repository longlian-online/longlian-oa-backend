package online.longlian.app.api.app;

import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.result.ResultCode;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;

import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;

public class TaskHandoverNoteApiTest extends BaseApiTest {

    @Test
    void shouldPersistHandoverNoteAcrossSubmitDraftRejectAndProxySubmit() {
        String token = createWorkflow();
        insertNode(1, 1, 1, "翻译");
        insertNode(2, 2, 1, "修图");
        insertNode(3, 2, 2, "嵌字");
        insertNode(4, 3, 1, "终审");

        insertInstance(1, 1, 1L, 2);
        insertInstance(2, 2, 1L, 2);
        insertInstance(3, 3, null, 1);
        insertInstance(4, 4, 1L, 2);

        // 1. 超过 500 字被参数校验拒绝
        authRequest(token)
                .body(Map.of("values", Map.of(), "handoverNote", "字".repeat(501)))
                .post("/app/task/instance/1/submit")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));

        // 2. 暂存携带交接备注并可读取，提交暂存后转正并清空暂存
        authRequest(token)
                .body(Map.of("values", Map.of(), "handoverNote", "  P4 角色译名暂定瑟蕾娜  "))
                .put("/app/task/instance/1/draft")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        authRequest(token)
                .get("/app/task/instance/1/draft")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.handoverNote", equalTo("P4 角色译名暂定瑟蕾娜"));

        authRequest(token)
                .post("/app/task/instance/1/draft/submit")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        authRequest(token)
                .get("/app/task/instance/1/detail")
                .then().statusCode(200)
                .body("data.submission.handoverNote", equalTo("P4 角色译名暂定瑟蕾娜"));

        // 3. 下一阶段（修图）能看到上一阶段（翻译）的置顶交接备注
        authRequest(token)
                .get("/app/task/instance/2/handover-notes")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data", hasSize(1))
                .body("data[0].taskInstanceId", equalTo("1"))
                .body("data[0].taskName", equalTo("翻译"))
                .body("data[0].handoverNote", equalTo("P4 角色译名暂定瑟蕾娜"));

        // 4. 打回重提后，仅取最新有效提交的交接备注
        authRequest(token)
                .body(Map.of("expectedRevision", "1", "reviewComment", "请统一第 11 页招牌译名"))
                .post("/app/task/instance/1/reject")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        authRequest(token)
                .get("/app/task/instance/2/handover-notes")
                .then().statusCode(200)
                .body("data", hasSize(0));

        authRequest(token)
                .body(Map.of("values", Map.of(), "handoverNote", "已定稿：星屑杂货铺"))
                .post("/app/task/instance/1/submit")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        authRequest(token)
                .get("/app/task/instance/2/handover-notes")
                .then().statusCode(200)
                .body("data", hasSize(1))
                .body("data[0].handoverNote", equalTo("已定稿：星屑杂货铺"));

        // 5. 并行阶段（修图常规提交 + 嵌字代提交）均填写交接备注，终审仅看到阶段 2 的两条备注（不含阶段 1）
        authRequest(token)
                .body(Map.of("values", Map.of(), "handoverNote", "P7 跨页已补齐"))
                .post("/app/task/instance/2/submit")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        String submittedAt = LocalDateTime.now().minusMinutes(5)
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        authRequest(token)
                .body(Map.of(
                        "assigneeId", "1",
                        "submittedAt", submittedAt,
                        "expectedRevision", "0",
                        "values", Map.of(),
                        "handoverNote", "P11 注释已竖排"))
                .post("/app/task/instance/3/proxy-submit")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        authRequest(token)
                .get("/app/task/instance/4/handover-notes")
                .then().statusCode(200)
                .body("data", hasSize(2))
                .body("data[0].taskName", equalTo("修图"))
                .body("data[0].handoverNote", equalTo("P7 跨页已补齐"))
                .body("data[1].taskName", equalTo("嵌字"))
                .body("data[1].handoverNote", equalTo("P11 注释已竖排"));

        // 6. 第一阶段本身没有上一阶段备注
        authRequest(token)
                .get("/app/task/instance/1/handover-notes")
                .then().statusCode(200)
                .body("data", hasSize(0));

        // 7. 版本列表保留历史版本的交接备注
        authRequest(token)
                .get("/app/task/instance/1/submissions")
                .then().statusCode(200)
                .body("data", hasSize(2))
                .body("data[0].handoverNote", equalTo("已定稿：星屑杂货铺"))
                .body("data[1].handoverNote", equalTo("P4 角色译名暂定瑟蕾娜"));

        // 8. 终审提交不填交接备注时为 null
        authRequest(token)
                .body(Map.of("values", Map.of()))
                .post("/app/task/instance/4/submit")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        authRequest(token)
                .get("/app/task/instance/4/detail")
                .then().statusCode(200)
                .body("data.submission.handoverNote", nullValue());
    }

    private String createWorkflow() {
        createUserWithOrganization(1L, "owner", "123456", "owner@example.com", 1L, 1L, "ORG_USER");
        jdbcTemplate.update(
                "INSERT INTO project_type (id, org_id, name, status, creator_id) VALUES (1, 1, '类型', 1, 1)");
        jdbcTemplate.update(
                "INSERT INTO project (id, org_id, type_id, title, alias, metadata, cover_file_id, description, status, creator_id, leader_id) "
                        + "VALUES (1, 1, 1, '企划', 'alias', '{}', 0, '描述', 1, 1, 1)");
        jdbcTemplate.update(
                "INSERT INTO item (id, project_id, title, task_template_id, creator_id) VALUES (1, 1, '项目', 0, 1)");
        jdbcTemplate.update(
                "INSERT INTO base_task (id, org_id, name, meta_schema, status, creator_id) VALUES (1, 1, '原子任务', '[]', 1, 1)");
        jdbcTemplate.update(
                "INSERT INTO item_task_flow (id, item_id, project_id, task_template_id, name) VALUES (1, 1, 1, 1, '任务流')");
        return loginAs("owner", "123456");
    }

    private void insertNode(long id, int sort, int parallelSort, String name) {
        jdbcTemplate.update(
                "INSERT INTO item_task_node (id, item_id, project_id, item_task_flow_id, base_task_id, name, meta_schema, sort, parallel_sort) "
                        + "VALUES (?, 1, 1, 1, 1, ?, '[]', ?, ?)",
                id, name, sort, parallelSort);
    }

    private void insertInstance(long id, long nodeId, Long assigneeId, int status) {
        jdbcTemplate.update(
                "INSERT INTO task_instance (id, project_id, item_id, item_task_node_id, task_flow_id, assignee_id, status) "
                        + "VALUES (?, 1, 1, ?, 1, ?, ?)",
                id, nodeId, assigneeId, status);
    }
}
