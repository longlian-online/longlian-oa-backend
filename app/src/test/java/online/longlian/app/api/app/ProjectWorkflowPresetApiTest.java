package online.longlian.app.api.app;

import online.longlian.app.api.BaseApiTest;
import online.longlian.app.api.fixture.ProjectFixture;
import online.longlian.app.api.fixture.WorkflowFixture;
import online.longlian.app.common.result.ResultCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;

class ProjectWorkflowPresetApiTest extends BaseApiTest {

    private static final long ORG_ID = 61000L;
    private static final long OWNER_ID = 61001L;
    private static final long LEADER_ID = 61002L;
    private static final long MEMBER_A_ID = 61003L;
    private static final long MEMBER_B_ID = 61004L;
    private static final long BYSTANDER_ID = 61005L;

    private ProjectFixture projectFixture;
    private WorkflowFixture workflowFixture;

    @BeforeEach
    void setUpFixtures() {
        projectFixture = new ProjectFixture(jdbcTemplate);
        workflowFixture = new WorkflowFixture(jdbcTemplate);
    }

    private void seedOrgAndProject() {
        createUserWithOrganization(OWNER_ID, "preset_owner", "123456", "p_owner@example.com",
                62001L, ORG_ID, "ORG_OWNER");
        createTestUser(LEADER_ID, "preset_leader", "123456", "p_leader@example.com");
        createOrganizationMember(62002L, ORG_ID, LEADER_ID, "ORG_USER");
        createTestUser(MEMBER_A_ID, "member_a", "123456", "p_a@example.com");
        createOrganizationMember(62003L, ORG_ID, MEMBER_A_ID, "ORG_USER");
        createTestUser(MEMBER_B_ID, "member_b", "123456", "p_b@example.com");
        createOrganizationMember(62004L, ORG_ID, MEMBER_B_ID, "ORG_USER");
        createTestUser(BYSTANDER_ID, "bystander", "123456", "p_by@example.com");
        createOrganizationMember(62005L, ORG_ID, BYSTANDER_ID, "ORG_USER");

        jdbcTemplate.update("UPDATE `user` SET nickname = '小a' WHERE id = ?", MEMBER_A_ID);
        jdbcTemplate.update("UPDATE `user` SET nickname = '小b' WHERE id = ?", MEMBER_B_ID);

        projectFixture.createProjectType(63001L, ORG_ID, "漫画", OWNER_ID);
        projectFixture.createProject(64001L, ORG_ID, 63001L, "A企划", LEADER_ID);
        jdbcTemplate.update(
                "INSERT INTO `project_workshop` (id, project_id, user_id) VALUES (?, ?, ?)",
                65001L, 64001L, LEADER_ID);

        workflowFixture.createBaseTask(66001L, ORG_ID, "翻译", OWNER_ID);
        workflowFixture.createBaseTask(66002L, ORG_ID, "嵌字", OWNER_ID);
        jdbcTemplate.update(
                "INSERT INTO `task_template` (id, org_id, name, description, status, scope, ref_count, creator_id) "
                        + "VALUES (?, ?, '常规汉化模板', '', 1, 2, 0, ?)",
                67001L, ORG_ID, OWNER_ID);
        useRequestOrg(ORG_ID);
    }

    @Test
    void shouldSaveAndReadPresetWithoutAutoAddingWorkshopMembers() {
        seedOrgAndProject();
        String leaderToken = loginAs("preset_leader", "123456");

        Map<String, Object> body = Map.of(
                "defaultTaskTemplateId", Long.toString(67001L),
                "assignees", List.of(
                        Map.of("baseTaskId", Long.toString(66001L), "userId", Long.toString(MEMBER_A_ID)),
                        Map.of("baseTaskId", Long.toString(66002L), "userId", Long.toString(MEMBER_B_ID))));

        authRequest(leaderToken)
                .body(body)
                .put("/app/projects/64001/workflow-preset")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        authRequest(leaderToken)
                .get("/app/projects/64001/workflow-preset")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.defaultTaskTemplateId", equalTo("67001"))
                .body("data.defaultTaskTemplateName", equalTo("常规汉化模板"))
                .body("data.templateUsable", equalTo(true))
                .body("data.assignees", hasSize(2))
                .body("data.assignees[0].baseTaskId", equalTo("66001"))
                .body("data.assignees[0].baseTaskName", equalTo("翻译"))
                .body("data.assignees[0].userId", equalTo(Long.toString(MEMBER_A_ID)))
                .body("data.assignees[0].nickname", equalTo("小a"))
                .body("data.assignees[1].baseTaskId", equalTo("66002"))
                .body("data.assignees[1].baseTaskName", equalTo("嵌字"))
                .body("data.assignees[1].userId", equalTo(Long.toString(MEMBER_B_ID)))
                .body("data.assignees[1].nickname", equalTo("小b"));

        Integer workshopCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM `project_workshop` WHERE project_id = 64001 AND deleted_at IS NULL",
                Integer.class);
        assertThat(workshopCount).isEqualTo(1);
    }

    @Test
    void shouldRejectNonManagerAndUnauthenticatedAccess() {
        seedOrgAndProject();

        request().get("/app/projects/64001/workflow-preset")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));

        String bystanderToken = loginAs("bystander", "123456");
        authRequest(bystanderToken)
                .get("/app/projects/64001/workflow-preset")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));

        authRequest(bystanderToken)
                .body(Map.of("assignees", List.of()))
                .put("/app/projects/64001/workflow-preset")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));
    }

    @Test
    void shouldRejectDeprecatedPersonalTemplateAndOmitDisabledTemplateTaskAndMember() {
        seedOrgAndProject();
        jdbcTemplate.update(
                "INSERT INTO `task_template` (id, org_id, name, description, status, scope, ref_count, creator_id) "
                        + "VALUES (?, ?, '废弃个人模板', '', 1, 1, 0, ?)",
                67002L, ORG_ID, LEADER_ID);

        String leaderToken = loginAs("preset_leader", "123456");
        authRequest(leaderToken)
                .body(Map.of(
                        "defaultTaskTemplateId", "67002",
                        "assignees", List.of(
                                Map.of("baseTaskId", "66001", "userId", Long.toString(MEMBER_A_ID)))))
                .put("/app/projects/64001/workflow-preset")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));

        // 若历史库仍挂着 scope=1 的默认模板，GET 表现等同未设置
        jdbcTemplate.update("UPDATE `project` SET default_task_template_id = 67002 WHERE id = 64001");
        authRequest(leaderToken)
                .get("/app/projects/64001/workflow-preset")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.defaultTaskTemplateId", nullValue())
                .body("data.defaultTaskTemplateName", nullValue())
                .body("data.templateUsable", equalTo(false));

        // 绑定组织通用模板后，组织所有者具备企划代管权限可直接读写
        authRequest(leaderToken)
                .body(Map.of(
                        "defaultTaskTemplateId", "67001",
                        "assignees", List.of(
                                Map.of("baseTaskId", "66001", "userId", Long.toString(MEMBER_A_ID)),
                                Map.of("baseTaskId", "66002", "userId", Long.toString(MEMBER_B_ID)))))
                .put("/app/projects/64001/workflow-preset")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        String ownerToken = loginAs("preset_owner", "123456");
        authRequest(ownerToken)
                .get("/app/projects/64001/workflow-preset")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.defaultTaskTemplateId", equalTo("67001"))
                .body("data.templateUsable", equalTo(true));

        // 禁用模板与「嵌字」原子任务后，GET 不再返回对应禁用对象，表现等同未设置
        jdbcTemplate.update("UPDATE `task_template` SET status = 0 WHERE id = 67001");
        jdbcTemplate.update("UPDATE `base_task` SET status = 0 WHERE id = 66002");

        authRequest(leaderToken)
                .get("/app/projects/64001/workflow-preset")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.defaultTaskTemplateId", nullValue())
                .body("data.defaultTaskTemplateName", nullValue())
                .body("data.templateUsable", equalTo(false))
                .body("data.assignees", hasSize(1))
                .body("data.assignees[0].baseTaskId", equalTo("66001"));

        // 再停用组员小a，分工列表为空
        jdbcTemplate.update("UPDATE `organization_member` SET status = 0 WHERE user_id = ?", MEMBER_A_ID);
        authRequest(leaderToken)
                .get("/app/projects/64001/workflow-preset")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.assignees", hasSize(0));
    }

    @Test
    void shouldCleanUpAssigneeRowsWhenUnreferencedBaseTaskDeleted() {
        seedOrgAndProject();
        String leaderToken = loginAs("preset_leader", "123456");
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("defaultTaskTemplateId", null);
        payload.put("assignees", List.of(Map.of("baseTaskId", "66001", "userId", Long.toString(MEMBER_A_ID))));

        authRequest(leaderToken)
                .body(payload)
                .put("/app/projects/64001/workflow-preset")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        String ownerToken = loginAs("preset_owner", "123456");
        authRequest(ownerToken)
                .delete("/orgadmin/task/base/66001")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            Integer remaining = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM `project_task_assignee` WHERE base_task_id = 66001",
                    Integer.class);
            assertThat(remaining).isZero();
        });
    }
}
