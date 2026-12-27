package online.longlian.app.api.app;

import online.longlian.app.api.BaseApiTest;
import online.longlian.app.api.fixture.ProjectFixture;
import online.longlian.app.common.result.ResultCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;

class ProjectMaintainerApiTest extends BaseApiTest {

    private static final long ORG_ID = 71000L;
    private static final long OWNER_ID = 71001L;
    private static final long LEADER_ID = 71002L;
    private static final long MAINTAINER_ID = 71003L;
    private static final long MEMBER_ID = 71004L;
    private static final long PROJECT_ID = 74001L;
    private static final long TYPE_ID = 73001L;

    private ProjectFixture projectFixture;

    @BeforeEach
    void setUpFixtures() {
        projectFixture = new ProjectFixture(jdbcTemplate);
    }

    private void seedOrgAndProject() {
        createUserWithOrganization(OWNER_ID, "mt_owner", "123456", "mt_owner@example.com",
                72001L, ORG_ID, "ORG_OWNER");
        createTestUser(LEADER_ID, "mt_leader", "123456", "mt_leader@example.com");
        createOrganizationMember(72002L, ORG_ID, LEADER_ID, "ORG_USER");
        createTestUser(MAINTAINER_ID, "mt_maintainer", "123456", "mt_maintainer@example.com");
        createOrganizationMember(72003L, ORG_ID, MAINTAINER_ID, "ORG_USER");
        createTestUser(MEMBER_ID, "mt_member", "123456", "mt_member@example.com");
        createOrganizationMember(72004L, ORG_ID, MEMBER_ID, "ORG_USER");

        projectFixture.createProjectType(TYPE_ID, ORG_ID, "漫画", OWNER_ID);
        projectFixture.createProject(PROJECT_ID, ORG_ID, TYPE_ID, "维护者测试企划", LEADER_ID);
        jdbcTemplate.update(
                "INSERT INTO `project_workshop` (id, project_id, user_id) VALUES (?, ?, ?)",
                75001L, PROJECT_ID, LEADER_ID);
        jdbcTemplate.update(
                "INSERT INTO `project_workshop` (id, project_id, user_id) VALUES (?, ?, ?)",
                75002L, PROJECT_ID, MEMBER_ID);
        useRequestOrg(ORG_ID);
    }

    @Test
    void shouldManageMaintainersEnforcePermissionSplitAndSortMembers() {
        seedOrgAndProject();
        String leaderToken = loginAs("mt_leader", "123456");
        String maintainerToken = loginAs("mt_maintainer", "123456");

        // 1. 负责人任命维护者：自动入工坊并发送任命通知
        authRequest(leaderToken)
                .body(Map.of("userId", Long.toString(MAINTAINER_ID)))
                .post("/app/projects/" + PROJECT_ID + "/maintainers")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        authRequest(leaderToken)
                .get("/app/projects/" + PROJECT_ID + "/maintainers")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.maxCount", equalTo(10))
                .body("data.list", hasSize(1))
                .body("data.list[0].userId", equalTo(Long.toString(MAINTAINER_ID)));

        Integer grantedNotifications = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM `user_notification` WHERE recipient_user_id = ? AND kind = 9 AND source_id = ?",
                Integer.class, MAINTAINER_ID, PROJECT_ID);
        assertThat(grantedNotifications).isEqualTo(1);

        // 2. 维护者查看详情：canManage=true, canAdminister=false, inWorkshop=true
        authRequest(maintainerToken)
                .get("/app/projects/" + PROJECT_ID)
                .then()
                .statusCode(200)
                .body("data.isLeader", equalTo(false))
                .body("data.isMaintainer", equalTo(true))
                .body("data.canManage", equalTo(true))
                .body("data.canAdminister", equalTo(false))
                .body("data.inWorkshop", equalTo(true));

        // 3. 成员列表按 负责人 -> 维护者 -> 普通成员 排序
        authRequest(leaderToken)
                .get("/app/projects/" + PROJECT_ID + "/members?pageNum=1&pageSize=12")
                .then()
                .statusCode(200)
                .body("data.list.userId", contains(
                        Long.toString(LEADER_ID),
                        Long.toString(MAINTAINER_ID),
                        Long.toString(MEMBER_ID)))
                .body("data.list[1].isMaintainer", equalTo(true));

        // 4. 维护者可以编辑企划，但不能增删维护者、转移负责人或删除企划
        authRequest(maintainerToken)
                .body(Map.of(
                        "title", "维护者改名企划",
                        "alias", "A",
                        "typeId", Long.toString(TYPE_ID),
                        "metadata", "{\"tags\":[]}",
                        "description", "desc"))
                .put("/app/projects/" + PROJECT_ID)
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        authRequest(maintainerToken)
                .body(Map.of("userId", Long.toString(MEMBER_ID)))
                .post("/app/projects/" + PROJECT_ID + "/maintainers")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));

        authRequest(maintainerToken)
                .body(Map.of("leaderId", Long.toString(MEMBER_ID)))
                .put("/app/projects/" + PROJECT_ID + "/leader")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));

        authRequest(maintainerToken)
                .delete("/app/projects/" + PROJECT_ID)
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));

        // 5. 维护者主动退出工坊时同步撤销维护者身份
        authRequest(maintainerToken)
                .delete("/app/projects/" + PROJECT_ID + "/workshop")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        authRequest(leaderToken)
                .get("/app/projects/" + PROJECT_ID + "/maintainers")
                .then()
                .statusCode(200)
                .body("data.list", hasSize(0));
    }

    @Test
    void shouldRevokeNotificationAndCleanMaintainerOnLeaderTransfer() {
        seedOrgAndProject();
        String leaderToken = loginAs("mt_leader", "123456");

        authRequest(leaderToken)
                .body(Map.of("userId", Long.toString(MAINTAINER_ID)))
                .post("/app/projects/" + PROJECT_ID + "/maintainers")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        // 转移负责人给原维护者：原维护者从维护者表移除，原负责人不保留维护者权限
        authRequest(leaderToken)
                .body(Map.of("leaderId", Long.toString(MAINTAINER_ID)))
                .put("/app/projects/" + PROJECT_ID + "/leader")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        String newLeaderToken = loginAs("mt_maintainer", "123456");
        authRequest(newLeaderToken)
                .get("/app/projects/" + PROJECT_ID + "/maintainers")
                .then()
                .statusCode(200)
                .body("data.list", hasSize(0));

        authRequest(leaderToken)
                .get("/app/projects/" + PROJECT_ID)
                .then()
                .statusCode(200)
                .body("data.isLeader", equalTo(false))
                .body("data.isMaintainer", equalTo(false))
                .body("data.canManage", equalTo(false))
                .body("data.canAdminister", equalTo(false));

        // 再次任命并移除，验证移除通知
        authRequest(newLeaderToken)
                .body(Map.of("userId", Long.toString(MEMBER_ID)))
                .post("/app/projects/" + PROJECT_ID + "/maintainers")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        authRequest(newLeaderToken)
                .delete("/app/projects/" + PROJECT_ID + "/maintainers/" + MEMBER_ID)
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        Integer revokedNotifications = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM `user_notification` WHERE recipient_user_id = ? AND kind = 10 AND source_id = ?",
                Integer.class, MEMBER_ID, PROJECT_ID);
        assertThat(revokedNotifications).isEqualTo(1);
    }
}
