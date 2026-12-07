package online.longlian.app.api.orgadmin;

import io.restassured.response.Response;
import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.result.ResultCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;

@DisplayName("组织站点导航管理与广场查询 API 测试")
class OrgAdminSiteApiTest extends BaseApiTest {

    @Test
    @DisplayName("广场端仅返回当前组织启用中的站点，按常驻优先、权重降序、ID 升序排列")
    void shouldSortPlazaSitesByResidentAndPriorityAndFilterDisabledOrCrossOrg() {
        createUserWithOrganization(1L, "owner", "123456", "owner@example.com", 1L, 10L, "ORG_OWNER");
        createTestUser(2L, "member", "123456", "member@example.com");
        createOrganizationMember(2L, 10L, 2L, "ORG_USER");
        createOrganization(20L, "其他组织");

        jdbcTemplate.update("""
                INSERT INTO organization_site
                    (id, org_id, name, url, group_name, icon, description, resident, priority, status, creator_id, created_at, deleted_at)
                VALUES
                    (1, 10, '普通低权', 'https://low.example.org', '协作工具', 'Globe', '说明1', 0, 10, 1, 1, '2026-12-01 10:00:00', NULL),
                    (2, 10, '常驻次权', 'https://res2.example.org', '手册与社群', 'BookOpen', '说明2', 1, 50, 1, 1, '2026-12-02 10:00:00', NULL),
                    (3, 10, '常驻高权', 'https://res1.example.org', '协作工具', 'Languages', '说明3', 1, 90, 1, 1, '2026-12-03 10:00:00', NULL),
                    (4, 10, '普通高权', 'https://high.example.org', '发布阵地', 'Tv', '说明4', 0, 80, 1, 1, '2026-12-04 10:00:00', NULL),
                    (5, 10, '已停用站点', 'https://disabled.example.org', '发布阵地', 'Globe', NULL, 1, 999, 0, 1, '2026-12-05 10:00:00', NULL),
                    (6, 20, '他组站点', 'https://other.example.org', '协作工具', 'Globe', NULL, 1, 999, 1, 1, '2026-12-05 10:00:00', NULL),
                    (7, 10, '已删站点', 'https://deleted.example.org', '协作工具', 'Globe', NULL, 1, 999, 1, 1, '2026-12-05 10:00:00', '2026-12-06 10:00:00')
                """);

        String memberToken = loginAs("member", "123456");
        String ownerToken = loginAs("owner", "123456");

        assertSuccess(authRequest(memberToken, 10L).get("/app/sites"))
                .body("data.id", contains("3", "2", "4", "1"))
                .body("data.name", contains("常驻高权", "常驻次权", "普通高权", "普通低权"))
                .body("data.resident", contains(true, true, false, false));

        assertSuccess(authRequest(ownerToken, 10L).get("/orgadmin/sites"))
                .body("data.total", equalTo(5))
                .body("data.list.id", contains("5", "3", "2", "4", "1"));

        assertSuccess(authRequest(ownerToken, 10L).get("/orgadmin/sites?keyword=发布阵地"))
                .body("data.total", equalTo(2))
                .body("data.list.id", contains("5", "4"));

        assertSuccess(authRequest(ownerToken, 10L).get("/orgadmin/sites/groups"))
                .body("data", contains("发布阵地", "协作工具", "手册与社群"));
    }

    @Test
    @DisplayName("完整增删改、常驻与状态切换链路，更新省略常驻或权重时保留原值")
    void shouldCreateUpdateToggleStatusAndDeleteSite() {
        createUserWithOrganization(1L, "owner", "123456", "owner@example.com", 1L, 10L, "ORG_OWNER");
        String token = loginAs("owner", "123456");

        assertSuccess(authRequest(token, 10L)
                .body(Map.of(
                        "name", "  ParaTranz 词条台  ",
                        "url", "  https://paratranz.cn/projects/1  ",
                        "groupName", " 协作工具 ",
                        "icon", "Languages",
                        "description", " 术语与词条协同 ",
                        "resident", true,
                        "priority", 60))
                .post("/orgadmin/sites"));

        Long siteId = jdbcTemplate.queryForObject(
                "SELECT id FROM organization_site WHERE org_id = 10 AND deleted_at IS NULL", Long.class);
        assertThat(siteId).isNotNull();

        assertSuccess(authRequest(token, 10L)
                .body(Map.of(
                        "name", "ParaTranz 翻译台",
                        "url", "https://paratranz.cn/projects/2",
                        "groupName", "   ",
                        "icon", "",
                        "description", ""))
                .put("/orgadmin/sites/" + siteId));

        Map<String, Object> updated = jdbcTemplate.queryForMap(
                "SELECT name, url, group_name, icon, description, resident, priority FROM organization_site WHERE id = ?",
                siteId);
        assertThat(updated.get("name")).isEqualTo("ParaTranz 翻译台");
        assertThat(updated.get("url")).isEqualTo("https://paratranz.cn/projects/2");
        assertThat(updated.get("group_name")).isNull();
        assertThat(updated.get("icon")).isNull();
        assertThat(updated.get("description")).isNull();
        assertThat(((Number) updated.get("resident")).intValue()).isEqualTo(1);
        assertThat(((Number) updated.get("priority")).intValue()).isEqualTo(60);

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
    @DisplayName("独立权限 org:sites 控制管理接口，跨组织与非法参数严格拦截")
    void shouldEnforceOrgSitesPermissionIsolationAndValidation() {
        createUserWithOrganization(1L, "ownerA", "123456", "ownerA@example.com", 1L, 10L, "ORG_OWNER");
        createTestUser(2L, "projectAdmin", "123456", "pa@example.com");
        createOrganizationMember(2L, 10L, 2L, "ORG_USER");
        createTestUser(3L, "siteAdmin", "123456", "sa@example.com");
        createOrganizationMember(3L, 10L, 3L, "ORG_USER");
        createOrganization(20L, "B组织");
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

        // 未登录拦截
        assertError(request().get("/app/sites"), ResultCode.UNAUTHORIZED);
        assertError(request().get("/orgadmin/sites"), ResultCode.UNAUTHORIZED);

        // 仅持有 org:projects 的管理员不能操作站点导航管理端，但可以浏览广场端
        assertError(authRequest(projectAdminToken, 10L).get("/orgadmin/sites"), ResultCode.UNAUTHORIZED_OPERATION);
        assertSuccess(authRequest(projectAdminToken, 10L).get("/app/sites"));

        // 持有 org:sites 的管理员可管理本组织站点
        assertSuccess(authRequest(siteAdminToken, 10L)
                .body(Map.of("name", "Wiki", "url", "https://wiki.example.org"))
                .post("/orgadmin/sites"));
        assertSuccess(authRequest(siteAdminToken, 10L).get("/orgadmin/sites"))
                .body("data.total", equalTo(1));

        // 跨组织与不存在 ID 拦截
        assertError(authRequest(siteAdminToken, 10L)
                .body(Map.of("name", "篡改", "url", "https://evil.example.org"))
                .put("/orgadmin/sites/99"), ResultCode.UNAUTHORIZED_OPERATION);
        assertError(authRequest(siteAdminToken, 10L)
                .delete("/orgadmin/sites/99999"), ResultCode.DATA_NOT_EXIT);

        // 非法协议与非法图标拦截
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
        String token = loginAs("owner", "123456");

        // 1. 超过 2MB 或非图片的 site_icon 上传被拒绝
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

        // 2. 合法申请 site_icon 上传并标记为已上传待绑定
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

        // 3. 创建站点并绑定自定义图标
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

        // 4. 广场端与管理端均返回 iconFileId 与带 SITE_ICON 缩放参数的 iconUrl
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

        // 5. 切换回内置 Lucide 图标时清空 icon_file_id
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
    @DisplayName("站点导航展示开关关闭后，广场接口返回空列表且组织列表透出关闭状态")
    void shouldToggleSiteNavigationVisibilityForOrganization() {
        createUserWithOrganization(1L, "owner", "123456", "owner@example.com", 1L, 10L, "ORG_OWNER");
        String token = loginAs("owner", "123456");

        assertSuccess(authRequest(token, 10L)
                .body(Map.of("name", "Wiki", "url", "https://wiki.example.org"))
                .post("/orgadmin/sites"));

        // 默认开启
        assertSuccess(authRequest(token, 10L).get("/orgadmin/sites/settings"))
                .body("data.enabled", equalTo(true));
        assertSuccess(authRequest(token, 10L).get("/app/sites"))
                .body("data", hasSize(1));
        assertSuccess(authRequest(token, 10L).get("/app/user/organizations"))
                .body("data[0].siteNavigationEnabled", equalTo(true));

        // 关闭开关
        assertSuccess(authRequest(token, 10L)
                .body(Map.of("enabled", false))
                .put("/orgadmin/sites/settings"));
        assertSuccess(authRequest(token, 10L).get("/orgadmin/sites/settings"))
                .body("data.enabled", equalTo(false));
        assertSuccess(authRequest(token, 10L).get("/app/sites"))
                .body("data", hasSize(0));
        assertSuccess(authRequest(token, 10L).get("/app/user/organizations"))
                .body("data[0].siteNavigationEnabled", equalTo(false));

        // 重新开启
        assertSuccess(authRequest(token, 10L)
                .body(Map.of("enabled", true))
                .put("/orgadmin/sites/settings"));
        assertSuccess(authRequest(token, 10L).get("/app/sites"))
                .body("data", hasSize(1));
    }
}
