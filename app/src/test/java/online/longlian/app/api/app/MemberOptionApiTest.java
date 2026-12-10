package online.longlian.app.api.app;

import online.longlian.app.api.BaseApiTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.nullValue;

@DisplayName("用户端选人列表本企划成员优先排序 API 测试")
class MemberOptionApiTest extends BaseApiTest {

    @Test
    @DisplayName("传入 projectId 时已加入本企划的成员排在前面并标记 projectMember，不传时按原顺序返回")
    void shouldPrioritizeJoinedProjectMembersWhenProjectIdProvided() {
        createUserWithOrganization(1L, "alpha", "123456", "alpha@example.com", 1L, 10L, "ORG_OWNER");
        createTestUser(2L, "zoe", "123456", "zoe@example.com");
        createTestUser(3L, "beta", "123456", "beta@example.com");
        jdbcTemplate.update("UPDATE `user` SET nickname = 'Alpha' WHERE id = 1");
        jdbcTemplate.update("UPDATE `user` SET nickname = 'Zoe' WHERE id = 2");
        jdbcTemplate.update("UPDATE `user` SET nickname = 'Beta' WHERE id = 3");
        createOrganizationMember(2L, 10L, 2L, "ORG_USER");
        createOrganizationMember(3L, 10L, 3L, "ORG_USER");

        jdbcTemplate.update("INSERT INTO project_type (id, org_id, name, status, creator_id) VALUES (1, 10, '漫画', 1, 1)");
        jdbcTemplate.update(
                "INSERT INTO project (id, org_id, type_id, title, alias, metadata, cover_file_id, description, status, creator_id) "
                        + "VALUES (100, 10, 1, '测试企划', '', '{}', 0, '', 1, 1)");
        // Zoe 加入本企划；Beta 加入后已退出（soft-deleted）
        jdbcTemplate.update("INSERT INTO project_workshop (id, user_id, project_id) VALUES (1, 2, 100)");
        jdbcTemplate.update("INSERT INTO project_workshop (id, user_id, project_id, deleted_at) VALUES (2, 3, 100, NOW())");

        // 另一组织的企划（不可泄漏）
        createOrganization(20L, "另一组织");
        jdbcTemplate.update("INSERT INTO project_type (id, org_id, name, status, creator_id) VALUES (2, 20, '漫画', 1, 1)");
        jdbcTemplate.update(
                "INSERT INTO project (id, org_id, type_id, title, alias, metadata, cover_file_id, description, status, creator_id) "
                        + "VALUES (200, 20, 2, '别组企划', '', '{}', 0, '', 1, 1)");
        jdbcTemplate.update("INSERT INTO project_workshop (id, user_id, project_id) VALUES (3, 3, 200)");

        String token = loginAs("alpha", "123456");

        // 1. 不传 projectId：按昵称排序，projectMember 为 null
        assertSuccess(authRequest(token, 10L).get("/app/members"))
                .body("data.userId", contains("1", "3", "2"))
                .body("data[0].projectMember", nullValue());

        // 2. 传当前组织企划 projectId=100：Zoe 排第一且 projectMember=true，已退出的 Beta 为 false
        assertSuccess(authRequest(token, 10L)
                .queryParam("projectId", "100")
                .get("/app/members"))
                .body("data.userId", contains("2", "1", "3"))
                .body("data[0].projectMember", equalTo(true))
                .body("data[1].projectMember", equalTo(false))
                .body("data[2].projectMember", equalTo(false));

        // 3. 传另一组织企划 projectId=200：不匹配任何成员，保持默认排序且全部 projectMember=false
        assertSuccess(authRequest(token, 10L)
                .queryParam("projectId", "200")
                .get("/app/members"))
                .body("data.userId", contains("1", "3", "2"))
                .body("data[0].projectMember", equalTo(false))
                .body("data[1].projectMember", equalTo(false))
                .body("data[2].projectMember", equalTo(false));
    }
}
