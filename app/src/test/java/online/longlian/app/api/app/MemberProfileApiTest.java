package online.longlian.app.api.app;

import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.result.ResultCode;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

public class MemberProfileApiTest extends BaseApiTest {

    @Test
    void shouldGetAndUpdateAndClearMyOrgProfile() {
        createUserWithOrganization(1L, "member1", "123456", "m1@example.com", 10L, 1L, "ORG_USER");
        String token = loginAs("member1", "123456");

        authRequest(token, 1L).get("/app/members/me").then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.memberId", equalTo("10"))
                .body("data.orgId", equalTo("1"))
                .body("data.orgRole", equalTo("ORG_USER"))
                .body("data.staffName", nullValue())
                .body("data.joinedAt", notNullValue());

        authRequest(token, 1L)
                .body(Map.of("staffName", "  星野译者  "))
                .patch("/app/members/me/profile").then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        authRequest(token, 1L).get("/app/members/me").then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.staffName", equalTo("星野译者"));

        // 空白字符串清空署名
        authRequest(token, 1L)
                .body(Map.of("staffName", "   "))
                .patch("/app/members/me/profile").then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT staff_name FROM organization_member WHERE id = 10", String.class)).isNull();

        // 再设置一次，再用 null 清空
        authRequest(token, 1L)
                .body(Map.of("staffName", "小樱"))
                .patch("/app/members/me/profile").then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        Map<String, Object> clearBody = new HashMap<>();
        clearBody.put("staffName", null);
        authRequest(token, 1L)
                .body(clearBody)
                .patch("/app/members/me/profile").then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT staff_name FROM organization_member WHERE id = 10", String.class)).isNull();
    }

    @Test
    void shouldIsolateStaffNameAcrossOrganizations() {
        createUserWithOrganization(1L, "member1", "123456", "m1@example.com", 10L, 1L, "ORG_USER");
        createOrganization(2L, "二组");
        createOrganizationMember(20L, 2L, 1L, "ORG_USER");
        String token = loginAs("member1", "123456");

        authRequest(token, 1L).body(Map.of("staffName", "一组署名")).patch("/app/members/me/profile").then()
                .statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()));
        authRequest(token, 2L).body(Map.of("staffName", "二组署名")).patch("/app/members/me/profile").then()
                .statusCode(200).body("code", equalTo(ResultCode.SUCCESS.getCode()));

        authRequest(token, 1L).get("/app/members/me").then()
                .statusCode(200).body("data.staffName", equalTo("一组署名"));
        authRequest(token, 2L).get("/app/members/me").then()
                .statusCode(200).body("data.staffName", equalTo("二组署名"));
    }

    @Test
    void shouldRejectOverlongStaffNameAndUnauthenticatedAccess() {
        createUserWithOrganization(1L, "member1", "123456", "m1@example.com", 10L, 1L, "ORG_USER");
        String token = loginAs("member1", "123456");

        authRequest(token, 1L)
                .body(Map.of("staffName", "名".repeat(51)))
                .patch("/app/members/me/profile").then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));

        request().get("/app/members/me").then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));
    }

    @Test
    void shouldExposeAndSearchStaffNameInOrgAdminMemberListAndTaskInstances() {
        createUserWithOrganization(1L, "orgadmin", "123456", "admin@example.com", 1L, 1L, "ORG_ADMIN");
        createTestUser(2L, "worker1", "123456", "w1@example.com");
        createOrganizationMember(2L, 1L, 2L, "ORG_USER");
        createTestUser(3L, "worker2", "123456", "w2@example.com");
        createOrganizationMember(3L, 1L, 3L, "ORG_USER");
        jdbcTemplate.update("UPDATE organization_member SET staff_name = '独家署名X' WHERE id = 2");

        String adminToken = loginAs("orgadmin", "123456");

        // 管理端组员列表返回 staffName 且支持按 staffName 模糊搜索
        authRequest(adminToken, 1L)
                .body(Map.of("pageNum", 1, "pageSize", 10, "keyword", "独家署名"))
                .post("/orgadmin/members").then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(1))
                .body("data.list", hasSize(1))
                .body("data.list[0].userId", equalTo("2"))
                .body("data.list[0].staffName", equalTo("独家署名X"));

        // 任务实例列表按 (orgId, userIds) 批量回填 assigneeStaffName
        projectFixture().createProjectType(1L, 1L, "漫画", 1L);
        projectFixture().createProject(10L, 1L, 1L, "企划A", 1L);
        workflowFixture().createBaseTask(1L, 1L, "翻译", 1L);
        workflowFixture().createBaseTask(2L, 1L, "嵌字", 1L);
        workflowFixture().createItem(100L, 10L, "第1话", 0L, 1L);
        workflowFixture().createItemTaskFlow(1000L, 100L, 10L, 0L, "默认流程");
        workflowFixture().createItemTaskNode(2001L, 1000L, 100L, 10L, 1L, "翻译", 1, 1);
        workflowFixture().createItemTaskNode(2002L, 1000L, 100L, 10L, 2L, "嵌字", 2, 1);
        LocalDateTime claimedAt = LocalDateTime.of(2026, 12, 4, 10, 0);
        workflowFixture().createClaimedTaskInstance(3001L, 10L, 100L, 2001L, 1000L, 2L, claimedAt);
        workflowFixture().createClaimedTaskInstance(3002L, 10L, 100L, 2002L, 1000L, 3L, claimedAt);

        authRequest(adminToken, 1L).get("/app/task/instance/item/100").then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.id", contains("3001", "3002"))
                .body("data.assigneeStaffName", contains("独家署名X", null));
    }
}
