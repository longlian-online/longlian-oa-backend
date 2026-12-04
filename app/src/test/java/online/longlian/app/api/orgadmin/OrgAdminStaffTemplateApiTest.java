package online.longlian.app.api.orgadmin;

import io.restassured.response.Response;
import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.result.ResultCode;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;

public class OrgAdminStaffTemplateApiTest extends BaseApiTest {

    @Test
    void shouldCompleteFullCrudAndDefaultExclusivityAndAppListOrdering() {
        createUserWithOrganization(1L, "orgadmin", "123456", "admin@example.com", 1L, 1L, "ORG_ADMIN");
        createTestUser(2L, "orguser", "123456", "user@example.com");
        createOrganizationMember(2L, 1L, 2L, "ORG_USER");
        String adminToken = loginAs("orgadmin", "123456");
        String userToken = loginAs("orguser", "123456");

        // 1. 创建首个模板：即使传 isDefault=false 也自动置为默认
        Response firstResp = authRequest(adminToken, 1L)
                .body(Map.of(
                        "name", "默认模板",
                        "itemTemplate", "{taskName}：{members}",
                        "isDefault", false,
                        "priority", 10))
                .post("/orgadmin/staff-templates");
        firstResp.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.name", equalTo("默认模板"))
                .body("data.groupMode", equalTo("BY_TASK_NAME"))
                .body("data.nameSource", equalTo("STAFF_NAME_FALLBACK_NICKNAME"))
                .body("data.includeScope", equalTo("ALL_CLAIMED"))
                .body("data.memberSeparator", equalTo("、"))
                .body("data.itemSeparator", equalTo("\n\n"))
                .body("data.isDefault", equalTo(true));
        String firstId = firstResp.jsonPath().getString("data.id");

        // 2. 创建第二个模板（非默认，高优先级）
        Map<String, Object> secondBody = new LinkedHashMap<>();
        secondBody.put("name", "按阶段模板");
        secondBody.put("description", "按阶段分组导出");
        secondBody.put("groupMode", "BY_STAGE");
        secondBody.put("nameSource", "NICKNAME_ONLY");
        secondBody.put("includeScope", "COMPLETED_ONLY");
        secondBody.put("headerTemplate", "=== STAFF ===");
        secondBody.put("itemTemplate", "[{stage}] {members}");
        secondBody.put("footerTemplate", "=== END ===");
        secondBody.put("memberSeparator", " / ");
        secondBody.put("itemSeparator", "\n");
        secondBody.put("isDefault", false);
        secondBody.put("priority", 50);

        Response secondResp = authRequest(adminToken, 1L)
                .body(secondBody)
                .post("/orgadmin/staff-templates");
        secondResp.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.isDefault", equalTo(false));
        String secondId = secondResp.jsonPath().getString("data.id");

        // 3. 用户端 GET /app/staff-templates 按 is_default DESC, priority DESC, id ASC 排序
        authRequest(userToken, 1L).get("/app/staff-templates").then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.id", contains(firstId, secondId))
                .body("data.isDefault", contains(true, false));

        // 4. 切换默认模板为第二个
        authRequest(adminToken, 1L).patch("/orgadmin/staff-templates/" + secondId + "/default").then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        authRequest(userToken, 1L).get("/app/staff-templates").then()
                .statusCode(200)
                .body("data.id", contains(secondId, firstId))
                .body("data.isDefault", contains(true, false));

        // 5. 详情查询与分页关键词搜索
        authRequest(adminToken, 1L).get("/orgadmin/staff-templates/" + secondId).then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.name", equalTo("按阶段模板"))
                .body("data.isDefault", equalTo(true));

        authRequest(adminToken, 1L).get("/orgadmin/staff-templates?keyword=阶段&orderDir=DESC").then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(1))
                .body("data.list", hasSize(1))
                .body("data.list[0].id", equalTo(secondId));

        // 6. 更新第一个模板并同时抢占默认
        authRequest(adminToken, 1L)
                .body(Map.of(
                        "name", "更新后模板",
                        "itemTemplate", "{member}：{tasks}",
                        "groupMode", "BY_MEMBER",
                        "isDefault", true,
                        "priority", 99))
                .put("/orgadmin/staff-templates/" + firstId).then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        authRequest(userToken, 1L).get("/app/staff-templates").then()
                .statusCode(200)
                .body("data.id", contains(firstId, secondId))
                .body("data.isDefault", contains(true, false));

        // 7. 软删除第一个模板后，同名可以重新创建
        authRequest(adminToken, 1L).delete("/orgadmin/staff-templates/" + firstId).then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT deleted_at IS NOT NULL FROM organization_staff_template WHERE id = ?",
                Boolean.class, Long.valueOf(firstId))).isTrue();

        authRequest(adminToken, 1L)
                .body(Map.of("name", "更新后模板", "itemTemplate", "{taskName}：{members}"))
                .post("/orgadmin/staff-templates").then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));
    }

    @Test
    void shouldRejectInvalidInputDuplicateNameCrossOrgAndUnauthorized() {
        createUserWithOrganization(1L, "orgadmin1", "123456", "a1@example.com", 1L, 1L, "ORG_ADMIN");
        createUserWithOrganization(2L, "orgadmin2", "123456", "a2@example.com", 2L, 2L, "ORG_ADMIN");
        createTestUser(3L, "orguser1", "123456", "u1@example.com");
        createOrganizationMember(3L, 1L, 3L, "ORG_USER");
        String admin1Token = loginAs("orgadmin1", "123456");
        String admin2Token = loginAs("orgadmin2", "123456");
        String user1Token = loginAs("orguser1", "123456");

        Response created = authRequest(admin1Token, 1L)
                .body(Map.of("name", "唯一模板", "itemTemplate", "{taskName}：{members}"))
                .post("/orgadmin/staff-templates");
        String templateId = created.jsonPath().getString("data.id");

        // 重名拒绝
        authRequest(admin1Token, 1L)
                .body(Map.of("name", "唯一模板", "itemTemplate", "{taskName}"))
                .post("/orgadmin/staff-templates").then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.OPERATION_FAIL.getCode()));

        // 非法枚举与空白 itemTemplate 拒绝
        authRequest(admin1Token, 1L)
                .body(Map.of("name", "非法枚举", "groupMode", "UNKNOWN", "itemTemplate", "{taskName}"))
                .post("/orgadmin/staff-templates").then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));

        authRequest(admin1Token, 1L)
                .body(Map.of("name", "空白条目", "itemTemplate", "   "))
                .post("/orgadmin/staff-templates").then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));

        // 跨组织越权拒绝
        authRequest(admin2Token, 2L).get("/orgadmin/staff-templates/" + templateId).then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));

        // 普通组员访问管理端接口拒绝
        authRequest(user1Token, 1L).get("/orgadmin/staff-templates").then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));

        // 未认证拒绝
        request().get("/orgadmin/staff-templates").then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.UNAUTHORIZED.getCode()));
    }
}
