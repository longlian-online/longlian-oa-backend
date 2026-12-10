package online.longlian.app.api.orgadmin;

import io.restassured.response.Response;
import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.result.ResultCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

@DisplayName("组织管理端协作概况 API 测试")
class OrgOverviewApiTest extends BaseApiTest {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Test
    @DisplayName("默认当年摘要、工种情况、成员在手与过滤排序聚合正确")
    void shouldAggregateOverviewSummaryBaseTasksAndMembers() {
        createUserWithOrganization(1L, "owner", "123456", "owner@example.com", 1L, 10L, "ORG_OWNER");
        createTestUser(2L, "alice", "123456", "alice@example.com");
        createTestUser(3L, "bob", "123456", "bob@example.com");
        createTestUser(4L, "disabled", "123456", "disabled@example.com");
        jdbcTemplate.update("UPDATE `user` SET nickname = '小爱' WHERE id = 2");
        jdbcTemplate.update("UPDATE `user` SET nickname = '阿波' WHERE id = 3");
        jdbcTemplate.update("UPDATE `user` SET nickname = '停用成员' WHERE id = 4");
        createOrganizationMember(2L, 10L, 2L, "ORG_USER");
        createOrganizationMember(3L, 10L, 3L, "ORG_USER");
        createOrganizationMember(4L, 10L, 4L, "ORG_USER");
        jdbcTemplate.update("UPDATE organization_member SET status = 0 WHERE id = 4");

        // 另一组织数据用于验证跨组织隔离
        createOrganization(20L, "另一组织");
        createOrganizationMember(99L, 20L, 1L, "ORG_OWNER");

        LocalDate today = LocalDate.now();
        LocalDate start = today.minusDays(29);
        LocalDateTime now = LocalDateTime.now();

        seedOverviewDataset(now);
        String token = loginAs("owner", "123456");

        // 1. 摘要接口（近 30 天）
        assertSuccess(authRequest(token, 10L)
                .queryParam("startDate", start.toString())
                .queryParam("endDate", today.toString())
                .get("/orgadmin/overview/summary"))
                .body("data.startDate", equalTo(start.toString()))
                .body("data.endDate", equalTo(today.toString()))
                .body("data.days", equalTo(30))
                .body("data.createdItemCount", equalTo(2))
                .body("data.completedItemCount", equalTo(1))
                .body("data.avgItemCompletionDays", notNullValue())
                .body("data.completedTaskCount", equalTo(2))
                .body("data.touchedProjectCount", equalTo(1))
                .body("data.firstPassRate", equalTo(50))
                .body("data.unclaimedSlotCount", equalTo(1))
                .body("data.staleOver7DaysCount", equalTo(1))
                .body("data.activeMemberCount", equalTo(2))
                .body("data.enabledMemberCount", equalTo(3))
                .body("data.projectTypes", hasSize(2))
                .body("data.trend.size()", greaterThanOrEqualTo(6));

        // 2. 默认不传日期时返回当年（1月1日至今）
        assertSuccess(authRequest(token, 10L)
                .get("/orgadmin/overview/summary"))
                .body("data.startDate", equalTo(today.withDayOfYear(1).toString()))
                .body("data.endDate", equalTo(today.toString()));

        // 3. 按企划类型过滤（类型 2 无数据）
        assertSuccess(authRequest(token, 10L)
                .queryParam("startDate", start.toString())
                .queryParam("endDate", today.toString())
                .queryParam("typeId", "2")
                .get("/orgadmin/overview/summary"))
                .body("data.completedTaskCount", equalTo(0))
                .body("data.unclaimedSlotCount", equalTo(0));

        // 4. 各环节情况接口（校验中位耗时剔除了前置等待时间、一次完成率、仅 1 人标记）
        assertSuccess(authRequest(token, 10L)
                .queryParam("startDate", start.toString())
                .queryParam("endDate", today.toString())
                .get("/orgadmin/overview/base-tasks"))
                .body("data", hasSize(2))
                .body("data[0].baseTaskId", equalTo("101"))
                .body("data[0].name", equalTo("翻译"))
                .body("data[0].unclaimedCount", equalTo(1))
                .body("data[0].inProgressCount", equalTo(1))
                .body("data[0].activeMemberCount", equalTo(1))
                .body("data[0].holdingMemberCount", equalTo(1))
                .body("data[0].completedCount", equalTo(1))
                .body("data[0].medianDurationDays", equalTo(1.0f))
                .body("data[0].firstPassRate", equalTo(100))
                .body("data[0].singleContributor", equalTo(true))
                .body("data[1].baseTaskId", equalTo("102"))
                .body("data[1].name", equalTo("校对"))
                .body("data[1].unclaimedCount", equalTo(0))
                .body("data[1].inProgressCount", equalTo(1))
                .body("data[1].completedCount", equalTo(1))
                .body("data[1].medianDurationDays", equalTo(2.0f))
                .body("data[1].firstPassRate", equalTo(0))
                .body("data[1].singleContributor", equalTo(true));

        // 5. 成员在手情况（排除停用成员，准确分类可提交 / 等前置 / 空闲，含固定分工与工种分布）
        assertSuccess(authRequest(token, 10L)
                .body(Map.of(
                        "startDate", start.toString(),
                        "endDate", today.toString(),
                        "loadState", "ALL",
                        "sortBy", "SUBMITTABLE_DESC",
                        "pageNum", 1,
                        "pageSize", 20))
                .post("/orgadmin/overview/members"))
                .body("data.counts.allCount", equalTo(3))
                .body("data.counts.submittableCount", equalTo(1))
                .body("data.counts.waitingOnlyCount", equalTo(1))
                .body("data.counts.idleCount", equalTo(1))
                .body("data.total", equalTo(3))
                .body("data.list.userId", contains("2", "3", "1"))
                .body("data.list[0].submittableCount", equalTo(1))
                .body("data.list[0].waitingCount", equalTo(0))
                .body("data.list[0].maxStaleDays", equalTo(8))
                .body("data.list[0].fixedAssignmentCount", equalTo(1))
                .body("data.list[0].periodCompletedCount", equalTo(1))
                .body("data.list[0].taskBreakdown[0].baseTaskName", equalTo("翻译"))
                .body("data.list[1].submittableCount", equalTo(0))
                .body("data.list[1].waitingCount", equalTo(1))
                .body("data.list[1].maxStaleDays", nullValue())
                .body("data.list[2].totalClaimedCount", equalTo(0));

        // 6. 按负载状态 + 关键词 + 工种过滤
        assertSuccess(authRequest(token, 10L)
                .body(Map.of(
                        "startDate", start.toString(),
                        "endDate", today.toString(),
                        "loadState", "WAITING_ONLY",
                        "baseTaskId", "102",
                        "keyword", "阿波",
                        "pageNum", 1,
                        "pageSize", 20))
                .post("/orgadmin/overview/members"))
                .body("data.total", equalTo(1))
                .body("data.list[0].userId", equalTo("3"));

        // 7. 非法日期区间拦截
        assertError(authRequest(token, 10L)
                .queryParam("startDate", today.toString())
                .queryParam("endDate", today.minusDays(1).toString())
                .get("/orgadmin/overview/summary"), ResultCode.PARAM_ERROR);
        assertError(authRequest(token, 10L)
                .queryParam("startDate", today.toString())
                .queryParam("endDate", today.plusDays(1).toString())
                .get("/orgadmin/overview/summary"), ResultCode.PARAM_ERROR);
    }

    @Test
    @DisplayName("仅持有 org:overview 权限的成员可访问协作概况与成员在手详情，不能访问成员列表")
    void shouldEnforceOrgOverviewPermissionBoundary() {
        createUserWithOrganization(1L, "owner", "123456", "owner@example.com", 1L, 10L, "ORG_OWNER");
        createTestUser(2L, "viewer", "123456", "viewer@example.com");
        createTestUser(3L, "plain", "123456", "plain@example.com");
        createOrganizationMember(2L, 10L, 2L, "ORG_USER");
        createOrganizationMember(3L, 10L, 3L, "ORG_USER");

        String ownerToken = loginAs("owner", "123456");
        String viewerToken = loginAs("viewer", "123456");
        String plainToken = loginAs("plain", "123456");

        // 创建仅含 org:overview 的自定义角色并分配给 viewer
        Response roleResp = authRequest(ownerToken, 10L)
                .body(Map.of("name", "概况只读", "permissionCodes", List.of("org:overview")))
                .post("/orgadmin/roles");
        assertSuccess(roleResp);
        long roleId = Long.parseLong(roleResp.jsonPath().getString("data.id"));
        assertSuccess(authRequest(ownerToken, 10L)
                .body(Map.of("roleIds", List.of(roleId)))
                .put("/orgadmin/members/2/roles"));

        // viewer 可以访问协作概况三接口和成员已接取任务详情，但不能访问成员管理列表
        assertSuccess(authRequest(viewerToken, 10L).get("/orgadmin/overview/summary"));
        assertSuccess(authRequest(viewerToken, 10L).get("/orgadmin/overview/base-tasks"));
        assertSuccess(authRequest(viewerToken, 10L)
                .body(Map.of("pageNum", 1, "pageSize", 20))
                .post("/orgadmin/overview/members"));
        assertSuccess(authRequest(viewerToken, 10L).get("/orgadmin/members/2/claimed-tasks"));
        assertError(authRequest(viewerToken, 10L)
                .body(Map.of("pageNum", 1, "pageSize", 20))
                .post("/orgadmin/members"), ResultCode.UNAUTHORIZED_OPERATION);

        // plain 无任何管理权限，全部拒绝
        assertError(authRequest(plainToken, 10L).get("/orgadmin/overview/summary"), ResultCode.UNAUTHORIZED_OPERATION);
        assertError(authRequest(plainToken, 10L).get("/orgadmin/overview/base-tasks"), ResultCode.UNAUTHORIZED_OPERATION);
        assertError(authRequest(plainToken, 10L)
                .body(Map.of("pageNum", 1, "pageSize", 20))
                .post("/orgadmin/overview/members"), ResultCode.UNAUTHORIZED_OPERATION);
    }

    private void seedOverviewDataset(LocalDateTime now) {
        jdbcTemplate.update("INSERT INTO project_type (id, org_id, name, status, creator_id) VALUES (1, 10, '漫画', 1, 1)");
        jdbcTemplate.update("INSERT INTO project_type (id, org_id, name, status, creator_id) VALUES (2, 10, '广播剧', 1, 1)");
        jdbcTemplate.update("INSERT INTO project_type (id, org_id, name, status, creator_id) VALUES (3, 20, '别组类型', 1, 1)");

        jdbcTemplate.update("INSERT INTO base_task (id, org_id, name, icon, meta_schema, status, creator_id) VALUES (101, 10, '翻译', 'Languages', '[]', 1, 1)");
        jdbcTemplate.update("INSERT INTO base_task (id, org_id, name, icon, meta_schema, status, creator_id) VALUES (102, 10, '校对', 'Check', '[]', 1, 1)");
        jdbcTemplate.update("INSERT INTO base_task (id, org_id, name, icon, meta_schema, status, creator_id) VALUES (103, 10, '已停用工种', 'Ban', '[]', 0, 1)");
        jdbcTemplate.update("INSERT INTO base_task (id, org_id, name, icon, meta_schema, status, creator_id) VALUES (201, 20, '别组工种', 'Languages', '[]', 1, 1)");

        jdbcTemplate.update(
                "INSERT INTO project (id, org_id, type_id, title, alias, metadata, cover_file_id, description, status, resource_status, creator_id) "
                        + "VALUES (1, 10, 1, '夏日重现', '', '{}', 0, '', 1, 1, 1)");
        jdbcTemplate.update(
                "INSERT INTO project (id, org_id, type_id, title, alias, metadata, cover_file_id, description, status, resource_status, creator_id) "
                        + "VALUES (2, 20, 3, '别组企划', '', '{}', 0, '', 1, 1, 1)");

        // 固定分工：用户 2 在企划 1 绑定了翻译
        jdbcTemplate.update(
                "INSERT INTO project_task_assignee (id, org_id, project_id, base_task_id, user_id) VALUES (1, 10, 1, 101, 2)");

        // Item 1：已完成（创建于 6 天前，完成于 1 天前）
        jdbcTemplate.update(
                "INSERT INTO item (id, project_id, title, task_template_id, status, creator_id, created_at, completed_at) VALUES (1, 1, '第1话', 0, 2, 1, ?, ?)",
                TS.format(now.minusDays(6)), TS.format(now.minusDays(1)));
        jdbcTemplate.update("INSERT INTO item_task_flow (id, item_id, project_id, task_template_id, name) VALUES (1, 1, 1, 1, '默认流程')");
        jdbcTemplate.update("INSERT INTO item_task_node (id, item_task_flow_id, item_id, project_id, base_task_id, name, meta_schema, sort, parallel_sort) VALUES (1, 1, 1, 1, 101, '翻译', '[]', 1, 1)");
        jdbcTemplate.update("INSERT INTO item_task_node (id, item_task_flow_id, item_id, project_id, base_task_id, name, meta_schema, sort, parallel_sort) VALUES (2, 1, 1, 1, 102, '校对', '[]', 2, 1)");

        // 翻译：4 天前接取，3 天前完成 -> 有效耗时 1.0 天，无驳回（一次完成）
        jdbcTemplate.update(
                "INSERT INTO task_instance (id, project_id, item_id, item_task_node_id, task_flow_id, assignee_id, status, claimed_at, completed_at, created_at) "
                        + "VALUES (1, 1, 1, 1, 1, 2, 3, ?, ?, ?)",
                TS.format(now.minusDays(4)), TS.format(now.minusDays(3)), TS.format(now.minusDays(6)));
        // 校对：5 天前提前接取，但前置阶段 3 天前才完成，1 天前完成 -> 有效耗时 = 3d - 1d = 2.0 天；含一条 REJECTED 记录（非一次完成）
        jdbcTemplate.update(
                "INSERT INTO task_instance (id, project_id, item_id, item_task_node_id, task_flow_id, assignee_id, status, claimed_at, completed_at, created_at) "
                        + "VALUES (2, 1, 1, 2, 1, 3, 3, ?, ?, ?)",
                TS.format(now.minusDays(5)), TS.format(now.minusDays(1)), TS.format(now.minusDays(6)));
        jdbcTemplate.update(
                "INSERT INTO task_submission (id, project_id, item_id, task_instance_id, item_task_node_id, submitter_id, version_no, metadata, status, created_at) "
                        + "VALUES (1, 1, 1, 2, 2, 3, 1, '{}', 2, ?)",
                TS.format(now.minusDays(2)));
        jdbcTemplate.update(
                "INSERT INTO task_submission (id, project_id, item_id, task_instance_id, item_task_node_id, submitter_id, version_no, metadata, status, created_at) "
                        + "VALUES (2, 1, 1, 2, 2, 3, 2, '{}', 1, ?)",
                TS.format(now.minusDays(1)));

        // Item 2：进行中（创建于 10 天前）
        jdbcTemplate.update(
                "INSERT INTO item (id, project_id, title, task_template_id, status, creator_id, created_at) VALUES (2, 1, '第2话', 0, 1, 1, ?)",
                TS.format(now.minusDays(10)));
        jdbcTemplate.update("INSERT INTO item_task_flow (id, item_id, project_id, task_template_id, name) VALUES (2, 2, 1, 1, '默认流程')");
        jdbcTemplate.update("INSERT INTO item_task_node (id, item_task_flow_id, item_id, project_id, base_task_id, name, meta_schema, sort, parallel_sort) VALUES (3, 2, 2, 1, 101, '翻译A', '[]', 1, 1)");
        jdbcTemplate.update("INSERT INTO item_task_node (id, item_task_flow_id, item_id, project_id, base_task_id, name, meta_schema, sort, parallel_sort) VALUES (4, 2, 2, 1, 101, '翻译B', '[]', 1, 2)");
        jdbcTemplate.update("INSERT INTO item_task_node (id, item_task_flow_id, item_id, project_id, base_task_id, name, meta_schema, sort, parallel_sort) VALUES (5, 2, 2, 1, 102, '校对', '[]', 2, 1)");

        // Stage 1: node 3 待接取 (unclaimed=1)，node 4 由用户 2 于 8 天前接取 (submittable, stale=8d >= 7)
        jdbcTemplate.update(
                "INSERT INTO task_instance (id, project_id, item_id, item_task_node_id, task_flow_id, assignee_id, status, created_at) "
                        + "VALUES (3, 1, 2, 3, 2, NULL, 1, ?)",
                TS.format(now.minusDays(10)));
        jdbcTemplate.update(
                "INSERT INTO task_instance (id, project_id, item_id, item_task_node_id, task_flow_id, assignee_id, status, claimed_at, created_at) "
                        + "VALUES (4, 1, 2, 4, 2, 2, 2, ?, ?)",
                TS.format(now.minusDays(8)), TS.format(now.minusDays(10)));
        // Stage 2: node 5 由用户 3 接取 (waiting 因为 Stage 1 未完)
        jdbcTemplate.update(
                "INSERT INTO task_instance (id, project_id, item_id, item_task_node_id, task_flow_id, assignee_id, status, claimed_at, created_at) "
                        + "VALUES (5, 1, 2, 5, 2, 3, 2, ?, ?)",
                TS.format(now.minusDays(7)), TS.format(now.minusDays(10)));

        // 另一组织已完成任务（不得泄漏到组织 10）
        jdbcTemplate.update(
                "INSERT INTO item (id, project_id, title, task_template_id, status, creator_id, created_at, completed_at) VALUES (9, 2, '别组第1话', 0, 2, 1, ?, ?)",
                TS.format(now.minusDays(3)), TS.format(now.minusDays(1)));
        jdbcTemplate.update("INSERT INTO item_task_flow (id, item_id, project_id, task_template_id, name) VALUES (9, 9, 2, 1, '别组流程')");
        jdbcTemplate.update("INSERT INTO item_task_node (id, item_task_flow_id, item_id, project_id, base_task_id, name, meta_schema, sort, parallel_sort) VALUES (9, 9, 9, 2, 201, '翻译', '[]', 1, 1)");
        jdbcTemplate.update(
                "INSERT INTO task_instance (id, project_id, item_id, item_task_node_id, task_flow_id, assignee_id, status, claimed_at, completed_at, created_at) "
                        + "VALUES (9, 2, 9, 9, 9, 1, 3, ?, ?, ?)",
                TS.format(now.minusDays(2)), TS.format(now.minusDays(1)), TS.format(now.minusDays(3)));
    }
}
