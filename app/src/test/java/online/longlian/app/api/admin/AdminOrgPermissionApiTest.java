package online.longlian.app.api.admin;

import io.restassured.response.Response;
import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.result.ResultCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.notNullValue;

@DisplayName("系统管理端-组织权限目录 API 测试")
class AdminOrgPermissionApiTest extends BaseApiTest {

    @Test
    @DisplayName("系统管理员可查询、新增、编辑、启停和删除未引用的权限定义")
    void shouldManageOrgPermissionsLifecycle() {
        String adminToken = createRootAdmin();

        assertSuccess(userRequest(adminToken)
                .get("/admin/org-permissions"))
                .body("data.size()", greaterThanOrEqualTo(14));

        assertSuccess(userRequest(adminToken)
                .queryParam("keyword", "org:projects")
                .queryParam("groupName", "内容与配置")
                .queryParam("status", "ENABLED")
                .get("/admin/org-permissions/"))
                .body("data.size()", equalTo(1));

        Response createResp = userRequest(adminToken)
                .body(Map.of(
                        "code", "org:custom-audit",
                        "name", "审计日志",
                        "groupName", "扩展",
                        "description", "查看组织审计日志",
                        "sortOrder", 200))
                .post("/admin/org-permissions");
        assertSuccess(createResp)
                .body("data.id", notNullValue())
                .body("data.code", equalTo("org:custom-audit"))
                .body("data.status", equalTo("ENABLED"));
        String permId = createResp.jsonPath().getString("data.id");

        assertError(userRequest(adminToken)
                .body(Map.of("code", "org:custom-audit", "name", "重复", "groupName", "扩展"))
                .post("/admin/org-permissions"), ResultCode.OPERATION_FAIL);

        assertSuccess(userRequest(adminToken)
                .body(Map.of(
                        "name", "审计日志管理",
                        "groupName", "安全与审计",
                        "description", "更新说明",
                        "sortOrder", 150))
                .put("/admin/org-permissions/" + permId))
                .body("data.code", equalTo("org:custom-audit"))
                .body("data.name", equalTo("审计日志管理"));

        assertSuccess(userRequest(adminToken)
                .body(Map.of("status", "DISABLED"))
                .patch("/admin/org-permissions/" + permId + "/status"));

        assertSuccess(userRequest(adminToken)
                .delete("/admin/org-permissions/" + permId));
    }

    @Test
    @DisplayName("已被组织角色引用的权限不可删除")
    void shouldRejectDeletingReferencedPermission() {
        String adminToken = createRootAdmin();
        createUserWithOrganization(1L, "owner", "123456", "owner@example.com", 1L, 1L, "ORG_OWNER");
        String ownerToken = loginAs("owner", "123456");

        assertSuccess(authRequest(ownerToken, 1L)
                .body(Map.of("name", "企划专员", "permissionIds", List.of(1L)))
                .post("/orgadmin/roles"));

        assertError(userRequest(adminToken)
                .delete("/admin/org-permissions/1"), ResultCode.OPERATION_FAIL);
    }
}
