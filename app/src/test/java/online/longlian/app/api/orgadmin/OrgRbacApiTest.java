package online.longlian.app.api.orgadmin;

import io.restassured.response.Response;
import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.result.ResultCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;

@DisplayName("组织管理端 RBAC 多角色与权限校验 API 测试")
class OrgRbacApiTest extends BaseApiTest {

    @Test
    @DisplayName("多角色权限取并集，未授权页面被拦截，平台停用权限对全员含所有者生效")
    void shouldEnforceMultiRolePermissionsAndPlatformDisable() {
        String sysAdminToken = createRootAdmin();
        createUserWithOrganization(1L, "owner", "123456", "owner@example.com", 1L, 10L, "ORG_OWNER");
        createTestUser(2L, "staff", "123456", "staff@example.com");
        createOrganizationMember(2L, 10L, 2L, "ORG_USER");

        String ownerToken = loginAs("owner", "123456");
        String staffToken = loginAs("staff", "123456");

        // 1. 普通成员未绑角色时无权访问任何管理端接口
        assertError(authRequest(staffToken, 10L)
                .body(Map.of("pageNum", 1, "pageSize", 10))
                .post("/orgadmin/projects"), ResultCode.UNAUTHORIZED_OPERATION);
        assertError(authRequest(staffToken, 10L)
                .get("/orgadmin/roles"), ResultCode.UNAUTHORIZED_OPERATION);

        // 2. 所有者查询所属组织（含全量权限）与可选权限、创建角色
        assertSuccess(userRequest(ownerToken)
                .get("/app/user/organizations"))
                .body("data[0].permissions", hasSize(14));
        assertSuccess(authRequest(ownerToken, 10L)
                .get("/orgadmin/roles/permissions"))
                .body("data", hasSize(14));

        Response emptyRole = authRequest(ownerToken, 10L)
                .body(Map.of("name", "空角色", "permissionIds", List.of()))
                .post("/orgadmin/roles");
        assertSuccess(emptyRole);
        long emptyRoleId = Long.parseLong(emptyRole.jsonPath().getString("data.id"));
        assertSuccess(authRequest(ownerToken, 10L)
                .get("/orgadmin/roles"))
                .body("data", hasSize(1));
        assertSuccess(authRequest(ownerToken, 10L)
                .delete("/orgadmin/roles/" + emptyRoleId));

        Response roleA = authRequest(ownerToken, 10L)
                .body(Map.of("name", "企划管", "description", "管理企划", "permissionIds", List.of(1L)))
                .post("/orgadmin/roles");
        assertSuccess(roleA);
        long roleAId = Long.parseLong(roleA.jsonPath().getString("data.id"));

        Response roleB = authRequest(ownerToken, 10L)
                .body(Map.of("name", "文件管", "description", "管理文件", "permissionIds", List.of(2L)))
                .post("/orgadmin/roles");
        assertSuccess(roleB);
        long roleBId = Long.parseLong(roleB.jsonPath().getString("data.id"));

        assertSuccess(authRequest(ownerToken, 10L)
                .get("/orgadmin/roles"))
                .body("data", hasSize(2));

        // 3. 所有者为普通成员同时分配两个角色，并在成员列表看到多角色
        assertSuccess(authRequest(ownerToken, 10L)
                .body(Map.of("roleIds", List.of(roleAId, roleBId)))
                .put("/orgadmin/members/2/roles"))
                .body("data", hasSize(2));
        assertSuccess(authRequest(ownerToken, 10L)
                .body(Map.of("pageNum", 1, "pageSize", 10))
                .post("/orgadmin/members"))
                .body("data.list.find { it.id == '2' }.roles", hasSize(2));

        // 4. 所属组织接口返回合并后的有效权限码
        assertSuccess(userRequest(staffToken)
                .get("/app/user/organizations"))
                .body("data[0].permissions", containsInAnyOrder("org:projects", "org:files"));

        // 5. 拥有 org:projects 和 org:files 时，对应接口放行，未授权的 org:webhooks 被拦截
        assertSuccess(authRequest(staffToken, 10L)
                .body(Map.of("pageNum", 1, "pageSize", 10))
                .post("/orgadmin/projects"));
        assertSuccess(authRequest(staffToken, 10L)
                .get("/orgadmin/files"));
        assertError(authRequest(staffToken, 10L)
                .get("/orgadmin/webhooks"), ResultCode.UNAUTHORIZED_OPERATION);

        // 6. 非所有者即便拥有管理角色，也不能进入角色管理页或分配角色
        assertError(authRequest(staffToken, 10L)
                .get("/orgadmin/roles"), ResultCode.UNAUTHORIZED_OPERATION);
        assertError(authRequest(staffToken, 10L)
                .body(Map.of("roleIds", List.of()))
                .put("/orgadmin/members/2/roles"), ResultCode.UNAUTHORIZED_OPERATION);

        // 7. 系统管理端停用 org:projects 后，角色持有者和 ORG_OWNER 均被拦截
        assertSuccess(userRequest(sysAdminToken)
                .body(Map.of("status", "DISABLED"))
                .patch("/admin/org-permissions/1/status"));

        assertError(authRequest(staffToken, 10L)
                .body(Map.of("pageNum", 1, "pageSize", 10))
                .post("/orgadmin/projects"), ResultCode.UNAUTHORIZED_OPERATION);
        assertError(authRequest(ownerToken, 10L)
                .body(Map.of("pageNum", 1, "pageSize", 10))
                .post("/orgadmin/projects"), ResultCode.UNAUTHORIZED_OPERATION);
    }

    @Test
    @DisplayName("角色列表与跨组织隔离：不能跨组织编辑、删除或分配角色")
    void shouldIsolateRolesAcrossOrganizations() {
        createUserWithOrganization(1L, "ownerA", "123456", "a@example.com", 1L, 10L, "ORG_OWNER");
        createUserWithOrganization(2L, "ownerB", "123456", "b@example.com", 2L, 20L, "ORG_OWNER");
        createTestUser(3L, "memberB", "123456", "mb@example.com");
        createOrganizationMember(3L, 20L, 3L, "ORG_USER");

        String tokenA = loginAs("ownerA", "123456");
        String tokenB = loginAs("ownerB", "123456");

        Response roleA = authRequest(tokenA, 10L)
                .body(Map.of("name", "A组织角色", "permissionIds", List.of(1L)))
                .post("/orgadmin/roles");
        assertSuccess(roleA);
        long roleAId = Long.parseLong(roleA.jsonPath().getString("data.id"));

        // 组织 B 所有者无法修改、删除或分配组织 A 的角色
        assertError(authRequest(tokenB, 20L)
                .body(Map.of("name", "篡改", "permissionIds", List.of(1L)))
                .put("/orgadmin/roles/" + roleAId), ResultCode.DATA_NOT_EXIT);
        assertError(authRequest(tokenB, 20L)
                .delete("/orgadmin/roles/" + roleAId), ResultCode.DATA_NOT_EXIT);
        assertError(authRequest(tokenB, 20L)
                .body(Map.of("roleIds", List.of(roleAId)))
                .put("/orgadmin/members/3/roles"), ResultCode.DATA_NOT_EXIT);

        // 组织 A 所有者可正常更新和删除自己的角色
        assertSuccess(authRequest(tokenA, 10L)
                .body(Map.of("name", "A组织角色已更新", "permissionIds", List.of(1L, 2L)))
                .put("/orgadmin/roles/" + roleAId))
                .body("data.name", equalTo("A组织角色已更新"))
                .body("data.permissions.code", hasItem("org:files"));

        assertSuccess(authRequest(tokenA, 10L)
                .delete("/orgadmin/roles/" + roleAId));
    }
}
