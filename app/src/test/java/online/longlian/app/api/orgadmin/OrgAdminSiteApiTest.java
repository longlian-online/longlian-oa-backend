package online.longlian.app.api.orgadmin;

import io.restassured.response.Response;
import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.OrganizationMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;

@DisplayName("组织站点导航管理与广场查询 API 测试")
class OrgAdminSiteApiTest extends BaseApiTest {

    @Autowired
    private OrganizationMapper organizationMapper;

    @Test
    @DisplayName("按分组权重降序与组内站点权重降序排列，未分组归入末尾，过滤停用与跨组织记录")
    void shouldSortPlazaAndAdminSitesByGroupWeightThenSiteWeight() {
        createUserWithOrganization(1L, "owner", "123456", "owner@example.com", 1L, 10L, "ORG_OWNER");
        jdbcTemplate.update("UPDATE organization SET site_navigation_enabled = 1 WHERE id = 10");
        createTestUser(2L, "member", "123456", "member@example.com");
        createOrganizationMember(2L, 10L, 2L, "ORG_USER");
        createOrganization(20L, "其他组织");

        jdbcTemplate.update("""
                INSERT INTO organization_site_group
                    (id, org_id, name, priority, creator_id, created_at, deleted_at)
                VALUES
                    (101, 10, '手册与社群', 60, 1, '2026-12-01 10:00:00', NULL),
                    (102, 10, '协作工具', 100, 1, '2026-12-02 10:00:00', NULL),
                    (103, 10, '发布阵地', 80, 1, '2026-12-03 10:00:00', NULL),
                    (104, 20, '他组分组', 999, 1, '2026-12-03 10:00:00', NULL)
                """);

        jdbcTemplate.update("""
                INSERT INTO organization_site
                    (id, org_id, group_id, name, url, icon, description, priority, status, creator_id, created_at, deleted_at)
                VALUES
                    (1, 10, 102, '协作低权', 'https://low.example.org', 'Globe', '说明1', 10, 1, 1, '2026-12-01 10:00:00', NULL),
                    (2, 10, 101, '手册站点', 'https://wiki.example.org', 'BookOpen', '说明2', 95, 1, 1, '2026-12-02 10:00:00', NULL),
                    (3, 10, 102, '协作高权', 'https://high.example.org', 'Languages', '说明3', 90, 1, 1, '2026-12-03 10:00:00', NULL),
                    (4, 10, 103, '发布站点', 'https://pub.example.org', 'Tv', '说明4', 80, 1, 1, '2026-12-04 10:00:00', NULL),
                    (5, 10, NULL, '未分组站点', 'https://misc.example.org', 'Globe', '说明5', 999, 1, 1, '2026-12-04 12:00:00', NULL),
                    (6, 10, 103, '已停用站点', 'https://disabled.example.org', 'Globe', NULL, 999, 0, 1, '2026-12-05 10:00:00', NULL),
                    (7, 20, 104, '他组站点', 'https://other.example.org', 'Globe', NULL, 999, 1, 1, '2026-12-05 10:00:00', NULL),
                    (8, 10, 102, '已删站点', 'https://deleted.example.org', 'Globe', NULL, 999, 1, 1, '2026-12-05 10:00:00', '2026-12-06 10:00:00')
                """);

        String memberToken = loginAs("member", "123456");
        String ownerToken = loginAs("owner", "123456");

        // 广场端顺序：协作工具(100): [3(90), 1(10)] -> 发布阵地(80): [4(80)] -> 手册与社群(60): [2(95)] -> 未分组: [5(999)]
        assertSuccess(authRequest(memberToken, 10L).get("/app/sites"))
                .body("data.id", contains("3", "1", "4", "2", "5"))
                .body("data.groupId", contains("102", "102", "103", "101", null))
                .body("data.groupName", contains("协作工具", "协作工具", "发布阵地", "手册与社群", null))
                .body("data.groupPriority", contains(100, 100, 80, 60, null));

        // 管理端包含已停用站点，同样遵循两级权重排序
        assertSuccess(authRequest(ownerToken, 10L).get("/orgadmin/sites"))
                .body("data.total", equalTo(6))
                .body("data.list.id", contains("3", "1", "6", "4", "2", "5"));

        // 按分组名关键词搜索
        assertSuccess(authRequest(ownerToken, 10L).get("/orgadmin/sites?keyword=发布阵地"))
                .body("data.total", equalTo(2))
                .body("data.list.id", contains("6", "4"));

        // 分组列表按分组权重降序返回，并带组内站点计数（含已停用、不含已删除）
        assertSuccess(authRequest(ownerToken, 10L).get("/orgadmin/sites/groups"))
                .body("data.id", contains("102", "103", "101"))
                .body("data.name", contains("协作工具", "发布阵地", "手册与社群"))
                .body("data.priority", contains(100, 80, 60))
                .body("data.siteCount", contains(2, 2, 1));
    }

    @Test
    @DisplayName("站点分组与站点完整增删改链路：删除分组时站点自动转为未分组，更新省略权重时保留原值")
    void shouldManageGroupsAndSitesEndToEnd() {
        createUserWithOrganization(1L, "owner", "123456", "owner@example.com", 1L, 10L, "ORG_OWNER");
        jdbcTemplate.update("UPDATE organization SET site_navigation_enabled = 1 WHERE id = 10");
        String token = loginAs("owner", "123456");

        // 1. 新增站点分组
        assertSuccess(authRequest(token, 10L)
                .body(Map.of("name", "  协作工具  ", "priority", 80))
                .post("/orgadmin/sites/groups"));
        assertError(authRequest(token, 10L)
                .body(Map.of("name", "协作工具"))
                .post("/orgadmin/sites/groups"), ResultCode.PARAM_ERROR);
        assertError(authRequest(token, 10L)
                .body(Map.of("name", "其他"))
                .post("/orgadmin/sites/groups"), ResultCode.PARAM_ERROR);

        Long groupId = jdbcTemplate.queryForObject(
                "SELECT id FROM organization_site_group WHERE org_id = 10 AND deleted_at IS NULL", Long.class);
        assertThat(groupId).isNotNull();

        // 2. 更新分组名称，省略 priority 时保留原权重 80；显式传 priority 时更新权重
        assertSuccess(authRequest(token, 10L)
                .body(Map.of("name", "核心工具台"))
                .put("/orgadmin/sites/groups/" + groupId));
        Map<String, Object> groupRow = jdbcTemplate.queryForMap(
                "SELECT name, priority FROM organization_site_group WHERE id = ?", groupId);
        assertThat(groupRow.get("name")).isEqualTo("核心工具台");
        assertThat(((Number) groupRow.get("priority")).intValue()).isEqualTo(80);

        assertSuccess(authRequest(token, 10L)
                .body(Map.of("name", "核心工具台", "priority", 85))
                .put("/orgadmin/sites/groups/" + groupId));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT priority FROM organization_site_group WHERE id = ?", Integer.class, groupId))
                .isEqualTo(85);

        // 3. 创建归属该分组的站点
        assertSuccess(authRequest(token, 10L)
                .body(Map.of(
                        "name", "  ParaTranz 词条台  ",
                        "url", "  https://paratranz.cn/projects/1  ",
                        "groupId", String.valueOf(groupId),
                        "icon", "Languages",
                        "description", " 术语与词条协同 ",
                        "priority", 60))
                .post("/orgadmin/sites"));

        Long siteId = jdbcTemplate.queryForObject(
                "SELECT id FROM organization_site WHERE org_id = 10 AND deleted_at IS NULL", Long.class);
        assertThat(siteId).isNotNull();

        // 4. 更新站点但保留原权重（省略 priority），清空图标与说明；随后显式更新站点权重
        assertSuccess(authRequest(token, 10L)
                .body(Map.of(
                        "name", "ParaTranz 翻译台",
                        "url", "https://paratranz.cn/projects/2",
                        "groupId", String.valueOf(groupId),
                        "icon", "",
                        "description", ""))
                .put("/orgadmin/sites/" + siteId));

        Map<String, Object> updated = jdbcTemplate.queryForMap(
                "SELECT name, url, group_id, icon, description, priority FROM organization_site WHERE id = ?",
                siteId);
        assertThat(updated.get("name")).isEqualTo("ParaTranz 翻译台");
        assertThat(updated.get("url")).isEqualTo("https://paratranz.cn/projects/2");
        assertThat(((Number) updated.get("group_id")).longValue()).isEqualTo(groupId);
        assertThat(updated.get("icon")).isNull();
        assertThat(updated.get("description")).isNull();
        assertThat(((Number) updated.get("priority")).intValue()).isEqualTo(60);

        assertSuccess(authRequest(token, 10L)
                .body(Map.of(
                        "name", "ParaTranz 翻译台",
                        "url", "https://paratranz.cn/projects/2",
                        "groupId", String.valueOf(groupId),
                        "priority", 65))
                .put("/orgadmin/sites/" + siteId));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT priority FROM organization_site WHERE id = ?", Integer.class, siteId))
                .isEqualTo(65);

        // 5. 删除该分组后，站点不被删除，自动转为未分组
        assertSuccess(authRequest(token, 10L).delete("/orgadmin/sites/groups/" + groupId));
        assertSuccess(authRequest(token, 10L).get("/app/sites"))
                .body("data", hasSize(1))
                .body("data[0].groupId", nullValue())
                .body("data[0].groupName", nullValue());

        // 6. 启停与删除站点
        assertSuccess(authRequest(token, 10L)
                .body(Map.of("status", "DISABLED"))
                .put("/orgadmin/sites/" + siteId + "/status"));
        assertSuccess(authRequest(token, 10L).get("/app/sites"))
                .body("data", hasSize(0));

        assertSuccess(authRequest(token, 10L)
                .body(Map.of("status", "ENABLED"))
                .put("/orgadmin/sites/" + siteId + "/status"));
        assertSuccess(authRequest(token, 10L).get("/app/sites"))
                .body("data", hasSize(1));

        assertSuccess(authRequest(token, 10L).delete("/orgadmin/sites/" + siteId));
        assertSuccess(authRequest(token, 10L).get("/app/sites"))
                .body("data", hasSize(0));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT deleted_at IS NOT NULL FROM organization_site WHERE id = ?", Boolean.class, siteId))
                .isTrue();
    }

    @Test
    @DisplayName("独立权限 org:sites 控制分组与站点接口，跨组织与非法参数严格拦截")
    void shouldEnforceOrgSitesPermissionIsolationAndValidation() {
        createUserWithOrganization(1L, "ownerA", "123456", "ownerA@example.com", 1L, 10L, "ORG_OWNER");
        createTestUser(2L, "projectAdmin", "123456", "pa@example.com");
        createOrganizationMember(2L, 10L, 2L, "ORG_USER");
        createTestUser(3L, "siteAdmin", "123456", "sa@example.com");
        createOrganizationMember(3L, 10L, 3L, "ORG_USER");
        createOrganization(20L, "B组织");
        jdbcTemplate.update(
                "INSERT INTO organization_site_group (id, org_id, name, priority, creator_id) VALUES (299, 20, 'B分组', 10, 1)");
        jdbcTemplate.update(
                "INSERT INTO organization_site (id, org_id, name, url, status, creator_id) VALUES (99, 20, 'B站点', 'https://b.example.org', 1, 1)");

        String ownerToken = loginAs("ownerA", "123456");
        String projectAdminToken = loginAs("projectAdmin", "123456");
        String siteAdminToken = loginAs("siteAdmin", "123456");

        Response roleProjects = authRequest(ownerToken, 10L)
                .body(Map.of("name", "仅企划管理", "permissionCodes", List.of("org:projects")))
                .post("/orgadmin/roles");
        long roleProjectsId = Long.parseLong(roleProjects.jsonPath().getString("data.id"));
        assertSuccess(authRequest(ownerToken, 10L)
                .body(Map.of("roleIds", List.of(roleProjectsId)))
                .put("/orgadmin/members/2/roles"));

        Response roleSites = authRequest(ownerToken, 10L)
                .body(Map.of("name", "站点管理员", "permissionCodes", List.of("org:sites")))
                .post("/orgadmin/roles");
        long roleSitesId = Long.parseLong(roleSites.jsonPath().getString("data.id"));
        assertSuccess(authRequest(ownerToken, 10L)
                .body(Map.of("roleIds", List.of(roleSitesId)))
                .put("/orgadmin/members/3/roles"));

        assertError(request().get("/app/sites"), ResultCode.UNAUTHORIZED);
        assertError(request().get("/orgadmin/sites"), ResultCode.UNAUTHORIZED);

        assertError(authRequest(projectAdminToken, 10L).get("/orgadmin/sites"), ResultCode.UNAUTHORIZED_OPERATION);
        assertError(authRequest(projectAdminToken, 10L).get("/orgadmin/sites/groups"), ResultCode.UNAUTHORIZED_OPERATION);
        assertSuccess(authRequest(projectAdminToken, 10L).get("/app/sites"));

        assertSuccess(authRequest(siteAdminToken, 10L)
                .body(Map.of("name", "Wiki", "url", "https://wiki.example.org"))
                .post("/orgadmin/sites"));
        assertSuccess(authRequest(siteAdminToken, 10L).get("/orgadmin/sites"))
                .body("data.total", equalTo(1));

        // 跨组织站点与分组拦截
        assertError(authRequest(siteAdminToken, 10L)
                .body(Map.of("name", "篡改", "url", "https://evil.example.org"))
                .put("/orgadmin/sites/99"), ResultCode.UNAUTHORIZED_OPERATION);
        assertError(authRequest(siteAdminToken, 10L)
                .body(Map.of("name", "跨组引用", "url", "https://evil.example.org", "groupId", "299"))
                .post("/orgadmin/sites"), ResultCode.UNAUTHORIZED_OPERATION);
        assertError(authRequest(siteAdminToken, 10L)
                .body(Map.of("name", "篡改分组"))
                .put("/orgadmin/sites/groups/299"), ResultCode.UNAUTHORIZED_OPERATION);
        assertError(authRequest(siteAdminToken, 10L)
                .delete("/orgadmin/sites/99999"), ResultCode.DATA_NOT_EXIT);
        assertError(authRequest(siteAdminToken, 10L)
                .delete("/orgadmin/sites/groups/99999"), ResultCode.DATA_NOT_EXIT);

        assertError(authRequest(siteAdminToken, 10L)
                .body(Map.of("name", "XSS", "url", "javascript:alert(1)"))
                .post("/orgadmin/sites"), ResultCode.PARAM_ERROR);
        assertError(authRequest(siteAdminToken, 10L)
                .body(Map.of("name", "坏图标", "url", "https://ok.example.org", "icon", "bad-icon"))
                .post("/orgadmin/sites"), ResultCode.PARAM_ERROR);
        assertError(authRequest(siteAdminToken, 10L)
                .body(Map.of("name", "冲突图标", "url", "https://ok.example.org", "icon", "Globe", "iconFileId", "123"))
                .post("/orgadmin/sites"), ResultCode.PARAM_ERROR);
    }

    @Test
    @DisplayName("支持通过 site_icon 上传并绑定自定义站点图标，返回缩放后的 iconUrl 并支持切换回内置图标")
    void shouldUploadBindAndSwitchCustomSiteIcon() {
        createUserWithOrganization(1L, "owner", "123456", "owner@example.com", 1L, 10L, "ORG_OWNER");
        jdbcTemplate.update("UPDATE organization SET site_navigation_enabled = 1 WHERE id = 10");
        String token = loginAs("owner", "123456");

        assertError(authRequest(token, 10L)
                .body(Map.of(
                        "fileName", "huge.png",
                        "fileExt", "png",
                        "fileSize", 3 * 1024 * 1024,
                        "fileMime", "image/png",
                        "bizType", "site_icon"))
                .post("/common/file/upload"), ResultCode.PARAM_ERROR);
        assertError(authRequest(token, 10L)
                .body(Map.of(
                        "fileName", "doc.pdf",
                        "fileExt", "pdf",
                        "fileSize", 1024,
                        "fileMime", "application/pdf",
                        "bizType", "site_icon"))
                .post("/common/file/upload"), ResultCode.PARAM_ERROR);

        Response uploadRes = authRequest(token, 10L)
                .body(Map.of(
                        "fileName", "bilibili.png",
                        "fileExt", "png",
                        "fileSize", 2048,
                        "fileMime", "image/png",
                        "bizType", "site_icon"))
                .post("/common/file/upload");
        assertSuccess(uploadRes);
        String iconFileId = uploadRes.jsonPath().getString("data.fileId");
        jdbcTemplate.update("UPDATE resource SET process_status = 3 WHERE id = ?", Long.parseLong(iconFileId));

        assertSuccess(authRequest(token, 10L)
                .body(Map.of(
                        "name", "哔哩哔哩",
                        "url", "https://www.bilibili.com",
                        "iconFileId", iconFileId))
                .post("/orgadmin/sites"));

        Long siteId = jdbcTemplate.queryForObject(
                "SELECT id FROM organization_site WHERE org_id = 10 AND deleted_at IS NULL", Long.class);
        assertThat(siteId).isNotNull();
        Integer resourceStatus = jdbcTemplate.queryForObject(
                "SELECT process_status FROM resource WHERE id = ?", Integer.class, Long.parseLong(iconFileId));
        assertThat(resourceStatus).isEqualTo(1);

        Response plazaRes = authRequest(token, 10L).get("/app/sites");
        assertSuccess(plazaRes)
                .body("data[0].iconFileId", equalTo(iconFileId));
        assertThat(plazaRes.jsonPath().getString("data[0].iconUrl"))
                .contains("eo-img.resize=w/128/h/128");

        Response adminRes = authRequest(token, 10L).get("/orgadmin/sites");
        assertSuccess(adminRes)
                .body("data.list[0].iconFileId", equalTo(iconFileId));
        assertThat(adminRes.jsonPath().getString("data.list[0].iconUrl"))
                .contains("eo-img.resize=w/128/h/128");

        assertSuccess(authRequest(token, 10L)
                .body(Map.of(
                        "name", "哔哩哔哩",
                        "url", "https://www.bilibili.com",
                        "icon", "Tv"))
                .put("/orgadmin/sites/" + siteId));

        Map<String, Object> switched = jdbcTemplate.queryForMap(
                "SELECT icon, icon_file_id FROM organization_site WHERE id = ?", siteId);
        assertThat(switched.get("icon")).isEqualTo("Tv");
        assertThat(switched.get("icon_file_id")).isNull();
    }

    @Test
    @DisplayName("站点导航展示开关默认关闭，开启后广场接口返回启用站点，再次关闭后返回空列表")
    void shouldToggleSiteNavigationVisibilityForOrganization() {
        createUserWithOrganization(1L, "owner", "123456", "owner@example.com", 1L, 10L, "ORG_OWNER");
        String token = loginAs("owner", "123456");

        assertSuccess(authRequest(token, 10L)
                .body(Map.of("name", "Wiki", "url", "https://wiki.example.org"))
                .post("/orgadmin/sites"));

        // 默认关闭（且不存在组织也按关闭返回）
        assertThat(organizationMapper.isSiteNavigationEnabled(999999L)).isFalse();
        assertSuccess(authRequest(token, 10L).get("/orgadmin/sites/settings"))
                .body("data.enabled", equalTo(false));
        assertSuccess(authRequest(token, 10L).get("/app/sites"))
                .body("data", hasSize(0));
        assertSuccess(authRequest(token, 10L).get("/app/user/organizations"))
                .body("data[0].siteNavigationEnabled", equalTo(false));

        // 开启开关
        assertSuccess(authRequest(token, 10L)
                .body(Map.of("enabled", true))
                .put("/orgadmin/sites/settings"));
        assertSuccess(authRequest(token, 10L).get("/orgadmin/sites/settings"))
                .body("data.enabled", equalTo(true));
        assertSuccess(authRequest(token, 10L).get("/app/sites"))
                .body("data", hasSize(1));
        assertSuccess(authRequest(token, 10L).get("/app/user/organizations"))
                .body("data[0].siteNavigationEnabled", equalTo(true));

        // 再次关闭
        assertSuccess(authRequest(token, 10L)
                .body(Map.of("enabled", false))
                .put("/orgadmin/sites/settings"));
        assertSuccess(authRequest(token, 10L).get("/app/sites"))
                .body("data", hasSize(0));
    }
}
