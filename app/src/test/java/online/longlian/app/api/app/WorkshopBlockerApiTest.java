package online.longlian.app.api.app;

import online.longlian.app.api.BaseApiTest;
import online.longlian.app.api.CosCdnApiTest;
import online.longlian.app.common.result.ResultCode;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;

import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;

@CosCdnApiTest
class WorkshopBlockerApiTest extends BaseApiTest {

    private static final DateTimeFormatter SQL_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Test
    void shouldListBlockersRespectingScopeThresholdRejectionAndOrgIsolation() {
        createUserWithOrganization(1L, "owner", "123456", "owner@example.com", 1L, 1L, "ORG_ADMIN");
        createTestUser(2L, "leader2", "123456", "leader2@example.com");
        jdbcTemplate.update(
                "INSERT INTO organization_member (id, org_id, user_id, org_role, status, created_at, updated_at) " +
                        "VALUES (2, 1, 2, 'ORG_USER', 1, NOW(), NOW())");
        String adminToken = loginAs("owner", "123456");
        String memberToken = loginAs("leader2", "123456");

        jdbcTemplate.update("INSERT INTO project_type (id, org_id, name, status, creator_id) VALUES (1, 1, '漫画', 1, 1)");

        // 企划 1（负责人=1），企划 2（负责人=2），企划 3（停用，应过滤）
        jdbcTemplate.update(
                "INSERT INTO project (id, org_id, type_id, title, alias, metadata, cover_file_id, description, status, resource_status, creator_id, leader_id) " +
                        "VALUES (1, 1, 1, '星尘旅社', 'stardust', '{}', 0, '描述', 1, 1, 1, 1), " +
                        "(2, 1, 1, '雨夜书店', 'rain', '{}', 0, '描述', 1, 1, 2, 2), " +
                        "(3, 1, 1, '停用企划', 'disabled', '{}', 0, '描述', 1, 0, 1, 1)");

        jdbcTemplate.update(
                "INSERT INTO item (id, project_id, title, sort, task_template_id, creator_id, status) " +
                        "VALUES (1, 1, '第 14 话', 1, 0, 1, 1), " +
                        "(2, 1, '第 13 话', 2, 0, 1, 1), " +
                        "(3, 2, '第一章', 1, 0, 2, 1), " +
                        "(4, 3, '停用话', 1, 0, 1, 1)");

        jdbcTemplate.update(
                "INSERT INTO item_task_flow (id, item_id, project_id, task_template_id, name) " +
                        "VALUES (1, 1, 1, 1, '任务流'), (2, 2, 1, 1, '任务流'), (3, 3, 2, 1, '任务流'), (4, 4, 3, 1, '任务流')");

        jdbcTemplate.update(
                "INSERT INTO base_task (id, org_id, name, meta_schema, status, creator_id) " +
                        "VALUES (1, 1, '翻译', '[]', 1, 1), (2, 1, '校对', '[]', 1, 1)");

        jdbcTemplate.update(
                "INSERT INTO item_task_node (id, item_task_flow_id, item_id, project_id, base_task_id, name, meta_schema, sort, parallel_sort) " +
                        "VALUES (1, 1, 1, 1, 1, '翻译', '[]', 1, 1), " +
                        "(2, 1, 1, 1, 2, '校对', '[]', 2, 1), " +
                        "(3, 2, 2, 1, 1, '翻译', '[]', 1, 1), " +
                        "(4, 3, 3, 2, 1, '翻译', '[]', 1, 1), " +
                        "(5, 4, 4, 3, 1, '翻译', '[]', 1, 1)");

        LocalDateTime now = LocalDateTime.now();
        String tenDaysAgo = now.minusDays(10).format(SQL_TIME);
        String eightDaysAgo = now.minusDays(8).format(SQL_TIME);
        String fourDaysAgo = now.minusDays(4).format(SQL_TIME);
        String twoDaysAgo = now.minusDays(2).format(SQL_TIME);

        // 项目 1：第 1 阶段翻译 8 天前完成；第 2 阶段校对由用户 2 提前在 10 天前认领，且 4 天前被打回 -> 停留 4 天
        // 项目 2：翻译 8 天前完成，但项目仍是 IN_PROGRESS -> 待标记完成 8 天
        // 项目 3（企划 2）：翻译无人接取，created_at/updated_at 为 2 天前 -> 停留 2 天
        // 项目 4（停用企划）：不应出现
        jdbcTemplate.update(
                "INSERT INTO task_instance (id, project_id, item_id, item_task_node_id, task_flow_id, assignee_id, claimed_at, status, revision, completed_at, created_at, updated_at) " +
                        "VALUES (1, 1, 1, 1, 1, 1, ?, 3, 1, ?, ?, ?), " +
                        "(2, 1, 1, 2, 1, 2, ?, 2, 2, NULL, ?, ?), " +
                        "(3, 1, 2, 3, 2, 1, ?, 3, 1, ?, ?, ?), " +
                        "(4, 2, 3, 4, 3, NULL, NULL, 1, 1, NULL, ?, ?), " +
                        "(5, 3, 4, 5, 4, NULL, NULL, 1, 1, NULL, ?, ?)",
                tenDaysAgo, eightDaysAgo, tenDaysAgo, eightDaysAgo,
                tenDaysAgo, tenDaysAgo, fourDaysAgo,
                tenDaysAgo, eightDaysAgo, tenDaysAgo, eightDaysAgo,
                twoDaysAgo, twoDaysAgo,
                tenDaysAgo, tenDaysAgo);

        jdbcTemplate.update(
                "INSERT INTO task_submission (id, project_id, item_id, task_instance_id, item_task_node_id, submitter_id, version_no, metadata, status, reviewer_id, reviewed_at, review_comment, created_at, updated_at) " +
                        "VALUES (1, 1, 1, 2, 2, 2, 1, '{}', 2, 1, ?, '请补校', ?, ?)",
                fourDaysAgo, eightDaysAgo, fourDaysAgo);

        // 1. 普通成员尝试查询全组织 -> 拒绝
        authRequest(memberToken)
                .body(Map.of("scope", "ORG", "pageNum", 1, "pageSize", 8))
                .post("/app/workshop/blockers")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));

        // 2. 普通成员查询我负责的 -> 只看到企划 2（雨夜书店）且 canViewOrg = false
        authRequest(memberToken)
                .body(Map.of("scope", "MINE", "pageNum", 1, "pageSize", 8))
                .post("/app/workshop/blockers")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.canViewOrg", equalTo(false))
                .body("data.total", equalTo(1))
                .body("data.list[0].projectId", equalTo("2"))
                .body("data.list[0].items[0].slots[0].kind", equalTo("UNCLAIMED"))
                .body("data.list[0].items[0].slots[0].staleDays", equalTo(2));

        // 3. 管理员查询全组织 -> 看到企划 1（2 项）和企划 2（1 项），不包含停用企划 3
        authRequest(adminToken)
                .body(Map.of("scope", "ORG", "pageNum", 1, "pageSize", 8))
                .post("/app/workshop/blockers")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.canViewOrg", equalTo(true))
                .body("data.total", equalTo(2))
                .body("data.summary.allItemCount", equalTo(3))
                .body("data.summary.unclaimedItemCount", equalTo(1))
                .body("data.summary.claimedStaleItemCount", equalTo(1))
                .body("data.summary.readyToCompleteItemCount", equalTo(1))
                .body("data.list[0].projectId", equalTo("1"))
                .body("data.list[0].items", hasSize(2))
                .body("data.list[0].items[0].itemId", equalTo("2"))
                .body("data.list[0].items[0].allCompleted", equalTo(true))
                .body("data.list[0].items[0].slots[0].instanceId", nullValue())
                .body("data.list[0].items[1].itemId", equalTo("1"))
                .body("data.list[0].items[1].slots[0].wasRejected", equalTo(true))
                .body("data.list[0].items[1].slots[0].staleDays", equalTo(4));

        // 4. 按超时天数 >= 7 筛选 -> 仅命中项目 2（8 天）
        authRequest(adminToken)
                .body(Map.of("scope", "ORG", "minStaleDays", 7, "pageNum", 1, "pageSize", 8))
                .post("/app/workshop/blockers")
                .then().statusCode(200)
                .body("data.total", equalTo(1))
                .body("data.summary.allItemCount", equalTo(1))
                .body("data.summary.readyToCompleteItemCount", equalTo(1))
                .body("data.list[0].items[0].itemId", equalTo("2"));

        // 5. 已接取未提交按组员（接取者）筛选：用户 2 接取了项目 1 的校对槽位 -> 命中项目 1
        authRequest(adminToken)
                .body(Map.of(
                        "scope", "ORG",
                        "blockerType", "CLAIMED_STALE",
                        "assigneeId", "2",
                        "pageNum", 1,
                        "pageSize", 8))
                .post("/app/workshop/blockers")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(1))
                .body("data.list[0].projectId", equalTo("1"))
                .body("data.list[0].items", hasSize(1))
                .body("data.list[0].items[0].itemId", equalTo("1"))
                .body("data.list[0].items[0].slots", hasSize(1))
                .body("data.list[0].items[0].slots[0].assigneeId", equalTo("2"));

        // 6. 组员筛选的是接取者而非企划负责人：用户 1 是企划 1 负责人但未接取当前未提交槽位 -> 返回空
        authRequest(adminToken)
                .body(Map.of(
                        "scope", "ORG",
                        "blockerType", "CLAIMED_STALE",
                        "assigneeId", "1",
                        "pageNum", 1,
                        "pageSize", 8))
                .post("/app/workshop/blockers")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(0))
                .body("data.list", hasSize(0));

        // 7. 非法组员 ID 校验拒绝
        authRequest(adminToken)
                .body(Map.of(
                        "scope", "ORG",
                        "blockerType", "CLAIMED_STALE",
                        "assigneeId", 0,
                        "pageNum", 1,
                        "pageSize", 8))
                .post("/app/workshop/blockers")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    @Test
    void shouldGateOrgScopeByPlanningOverridePermissionRatherThanRole() {
        createUserWithOrganization(1L, "owner", "123456", "owner@example.com", 1L, 1L, "ORG_OWNER");
        createTestUser(2L, "override_member", "123456", "override@example.com");
        createTestUser(3L, "files_only_admin", "123456", "files@example.com");

        jdbcTemplate.update(
                "INSERT INTO organization_member (id, org_id, user_id, org_role, status, created_at, updated_at) " +
                        "VALUES (2, 1, 2, 'ORG_USER', 1, NOW(), NOW()), " +
                        "(3, 1, 3, 'ORG_ADMIN', 1, NOW(), NOW())");

        // 角色 10：仅具备企划代管权限（org:planning-override）-> 授予普通成员 2
        // 角色 11：仅具备文件管理权限（org:files）-> 授予 ORG_ADMIN 成员 3
        jdbcTemplate.update(
                "INSERT INTO org_role (id, org_id, name, description) VALUES " +
                        "(10, 1, '企划代管员', '仅企划代管'), " +
                        "(11, 1, '文件管理员', '仅文件管理')");
        jdbcTemplate.update(
                "INSERT INTO org_role_permission (id, org_id, role_id, permission_code) VALUES " +
                        "(101, 1, 10, 'org:planning-override'), " +
                        "(102, 1, 11, 'org:files')");
        jdbcTemplate.update(
                "INSERT INTO org_member_role (id, org_id, member_id, role_id) VALUES " +
                        "(201, 1, 2, 10), " +
                        "(202, 1, 3, 11)");

        String ownerToken = loginAs("owner", "123456");
        String overrideMemberToken = loginAs("override_member", "123456");
        String filesOnlyAdminToken = loginAs("files_only_admin", "123456");

        // 1. 具备 org:planning-override 的普通成员可查看全组织阻塞
        authRequest(overrideMemberToken)
                .body(Map.of("scope", "ORG", "pageNum", 1, "pageSize", 8))
                .post("/app/workshop/blockers")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.canViewOrg", equalTo(true));

        // 2. 即使 org_role=ORG_ADMIN，但缺少 org:planning-override 权限 -> 拒绝查看全组织阻塞
        authRequest(filesOnlyAdminToken)
                .body(Map.of("scope", "ORG", "pageNum", 1, "pageSize", 8))
                .post("/app/workshop/blockers")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));

        authRequest(filesOnlyAdminToken)
                .body(Map.of("scope", "MINE", "pageNum", 1, "pageSize", 8))
                .post("/app/workshop/blockers")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.canViewOrg", equalTo(false));

        // 3. 组织所有者天然具备全部权限，可查看全组织阻塞
        authRequest(ownerToken)
                .body(Map.of("scope", "ORG", "pageNum", 1, "pageSize", 8))
                .post("/app/workshop/blockers")
                .then().statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.canViewOrg", equalTo(true));
    }
}
