package online.longlian.app.api.app;

import com.fasterxml.jackson.databind.JsonNode;
import io.restassured.response.Response;
import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.infra.mail.SmtpMailClient;
import online.longlian.app.infra.outbox.OutboxDispatcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

public class TaskAssignApiTest extends BaseApiTest {

    @Autowired
    private OutboxDispatcher outboxDispatcher;
    @MockitoBean
    private SmtpMailClient mailUtil;

    private String owner;
    private String member;

    @BeforeEach
    void createFixture() {
        createUserWithOrganization(1L, "assignowner", "123456", "assignowner@example.com", 1L, 1L, "ORG_USER");
        createTestUser(2L, "assignmember", "123456", "assignmember@example.com");
        createOrganizationMember(2L, 1L, 2L, "ORG_USER");
        projectFixture().createProjectType(1L, 1L, "类型", 1L);
        projectFixture().createProject(1L, 1L, 1L, "分配企划", 1L);
        workflowFixture().createItem(1L, 1L, "分配项目", 0L, 1L);
        workflowFixture().createBaseTask(1L, 1L, "翻译", 1L);
        workflowFixture().createItemTaskFlow(1L, 1L, 1L, 0L, "任务流");
        workflowFixture().createItemTaskNode(1L, 1L, 1L, 1L, 1L, "翻译", 1, 1);
        workflowFixture().createTaskInstance(1L, 1L, 1L, 1L, 1L, 1);
        owner = loginAs("assignowner", "123456");
        member = loginAs("assignmember", "123456");
    }

    /** 负责人把未接取任务分给组员后，任务直接归属该组员，并发送分配通知。 */
    @Test
    void shouldAssignPendingTaskToMemberWithoutManualClaim() {
        Response assigned = assign(owner, 2L, "0");
        assertCode(assigned, ResultCode.SUCCESS);
        assigned.then().body("data.autoJoinedProject", equalTo(true));

        assertThat(status(1L)).isEqualTo(2);
        assertThat(assignee(1L)).isEqualTo(2L);
        assertThat(jdbcTemplate.queryForObject("SELECT claimed_at FROM task_instance WHERE id=1", Object.class)).isNotNull();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM project_workshop WHERE project_id=1 AND user_id=2 AND deleted_at IS NULL", Integer.class))
                .isEqualTo(1);
        authRequest(member).queryParam("bucket", "SUBMITTABLE").get("/app/task/instance/mine").then()
                .statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.list.instanceId", equalTo(List.of("1")));

        Map<String, Object> notification = jdbcTemplate.queryForMap("SELECT * FROM user_notification");
        assertThat(notification.get("recipient_user_id")).isEqualTo(2L);
        assertThat(((Number) notification.get("kind")).intValue()).isEqualTo(3);
        assertThat(notification.get("source_id")).isEqualTo(1L);
        Map<String, Object> email = jdbcTemplate.queryForMap("SELECT * FROM outbox_message");
        JsonNode payload = payloadOf(email);
        assertThat(payload.get("kind").asText()).isEqualTo("TASK_ASSIGNED");
        assertThat(payload.get("recipientUserId").asLong()).isEqualTo(2L);
        assertThat(payload.get("sourceId").asLong()).isEqualTo(1L);
        assertThat(String.valueOf(email.get("dedupe_key"))).isEqualTo(String.valueOf(notification.get("id")));

        authRequest(member).get("/app/notifications").then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.list.kind", equalTo(List.of("TASK_ASSIGNED")))
                .body("data.list.sourceId", equalTo(List.of("1")))
                .body("data.list.source.taskSlot.name", equalTo(List.of("翻译")));

        outboxDispatcher.dispatch(testNow().plusSeconds(1));
        verify(mailUtil).send(argThat(mail -> mail.to().contains("assignmember@example.com")
                && "任务分配".equals(mail.subject())
                && mail.htmlBody().contains("已分配给你，无需手动领取。")
                && mail.htmlBody().contains("target=/dashboard/planning/")
                && mail.htmlBody().contains("taskInstanceId%3D1")));
    }



    /** 关闭邮件通知只跳过投递，站内信和任务归属仍保留。 */
    @Test
    void shouldKeepInboxAndSkipEmailWhenNotificationsDisabled() {
        userRequest(member).body(Map.of("config", Map.of("emailNotificationsEnabled", false)))
                .patch("/app/user/config").then().statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()));

        assertCode(assign(owner, 2L, "0"), ResultCode.SUCCESS);
        outboxDispatcher.dispatch(testNow().plusSeconds(1));

        assertThat(jdbcTemplate.queryForObject("SELECT status FROM outbox_message", Integer.class)).isEqualTo(5);
        verify(mailUtil, never()).send(any());
        authRequest(member).get("/app/notifications").then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.list.kind", equalTo(List.of("TASK_ASSIGNED")));
        assertThat(assignee(1L)).isEqualTo(2L);
    }

    @Test
    void shouldRejectAssignmentWithoutAuthentication() {
        request().body(body(2L, "0")).post("/app/task/instance/1/assign").then()
                .statusCode(200).body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));
        assertPending();
    }

    @Test
    void shouldRejectAssignmentWithInvalidAssignee() {
        assertCode(assign(owner, 0L, "0"), ResultCode.PARAM_ERROR);
        assertPending();
    }

    @Test
    void shouldRejectAssignmentByNonCreator() {
        assertCode(assign(member, 1L, "0"), ResultCode.UNAUTHORIZED_OPERATION);
        assertPending();
        assertThat(notifications()).isZero();
    }

    /** 管理员可分配他人企划任务，但不能改变企划创建者。 */
    @ParameterizedTest
    @ValueSource(strings = {"ORG_ADMIN", "ORG_OWNER"})
    void shouldAllowOrganizationAdministratorToAssignTask(String role) {
        createTestUser(3L, "assignadmin", "123456", "assignadmin@example.com");
        createOrganizationMember(3L, 1L, 3L, role);
        assertCode(assign(loginAs("assignadmin", "123456"), 2L, "0"), ResultCode.SUCCESS);
        assertThat(status(1L)).isEqualTo(2);
        assertThat(assignee(1L)).isEqualTo(2L);
        assertThat(notifications()).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT creator_id FROM project WHERE id=1", Long.class)).isEqualTo(1L);
    }

    @Test
    void shouldRejectAssignmentToUserOutsideOrganization() {
        createTestUser(3L, "outsider", "123456", "outsider@example.com");
        assertCode(assign(owner, 3L, "0"), ResultCode.PARAM_ERROR);
        assertPending();
        assertThat(notifications()).isZero();
    }

    @Test
    void shouldRejectAssignmentOfAlreadyClaimedTask() {
        assertCode(authRequest(member).post("/app/task/instance/1/claim"), ResultCode.SUCCESS);
        int before = notifications();
        assertCode(assign(owner, 2L, "1"), ResultCode.OPERATION_FAIL);
        assertThat(assignee(1L)).isEqualTo(2L);
        assertThat(notifications()).isEqualTo(before);
    }

    @Test
    void shouldRejectRepeatedAssignmentAfterSuccess() {
        assertCode(assign(owner, 2L, "0"), ResultCode.SUCCESS);
        int before = notifications();
        assertCode(assign(owner, 2L, "1"), ResultCode.OPERATION_FAIL);
        assertThat(status(1L)).isEqualTo(2);
        assertThat(notifications()).isEqualTo(before);
    }

    private Response assign(String token, long assigneeId, String revision) {
        return authRequest(token).body(body(assigneeId, revision)).post("/app/task/instance/1/assign");
    }

    private static Map<String, Object> body(long assigneeId, String revision) {
        return Map.of("assigneeId", assigneeId, "expectedRevision", revision);
    }

    private void assertCode(Response response, ResultCode code) {
        response.then().statusCode(200).body("code", equalTo(code.getCode()));
        if (code != ResultCode.SUCCESS) {
            response.then().body("data", nullValue());
        }
    }

    private void assertPending() {
        assertThat(status(1L)).isEqualTo(1);
        assertThat(assignee(1L)).isNull();
    }

    private int status(long id) {
        return jdbcTemplate.queryForObject("SELECT status FROM task_instance WHERE id=?", Integer.class, id);
    }

    private Long assignee(long id) {
        return jdbcTemplate.queryForObject("SELECT assignee_id FROM task_instance WHERE id=?", Long.class, id);
    }

    private int notifications() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM user_notification", Integer.class);
    }

    private static JsonNode payloadOf(Map<String, Object> row) {
        Object payload = row.get("payload");
        String json = payload instanceof byte[] bytes
                ? new String(bytes, StandardCharsets.UTF_8) : String.valueOf(payload);
        return readJson(json);
    }
}
