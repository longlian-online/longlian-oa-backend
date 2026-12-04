package online.longlian.app.api.orgadmin;

import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.result.ResultCode;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.startsWith;

public class OrgWebhookApiTest extends BaseApiTest {

    @Test
    void shouldCreateListUpdateRotateSecretAndDeleteEndpoint() {
        createUserWithOrganization(1L, "orgadmin", "123456", "orgadmin@example.com", 1L, 1L, "ORG_ADMIN");
        String token = loginAs("orgadmin", "123456");

        String secret = authRequest(token)
                .body(Map.of(
                        "name", "QQ 群播报",
                        "url", "https://bot.example.com/hook",
                        "events", List.of("project.created", "task.submitted")))
                .post("/orgadmin/webhooks")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.secret", startsWith("whsec_"))
                .extract().path("data.secret");
        assertThat(secret).startsWith("whsec_");

        String endpointId = authRequest(token)
                .get("/orgadmin/webhooks")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data", hasSize(1))
                .body("data[0].name", equalTo("QQ 群播报"))
                .body("data[0].url", equalTo("https://bot.example.com/hook"))
                .body("data[0].status", equalTo("ENABLED"))
                .extract().path("data[0].id").toString();

        authRequest(token)
                .body(Map.of(
                        "name", "Discord 播报",
                        "url", "https://discord.example.com/hook",
                        "events", List.of("item.completed"),
                        "enabled", false))
                .put("/orgadmin/webhooks/" + endpointId)
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        authRequest(token)
                .get("/orgadmin/webhooks")
                .then()
                .body("data[0].name", equalTo("Discord 播报"))
                .body("data[0].status", equalTo("DISABLED"));

        String rotated = authRequest(token)
                .post("/orgadmin/webhooks/" + endpointId + "/rotate-secret")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.secret", startsWith("whsec_"))
                .extract().path("data.secret");
        assertThat(rotated).isNotEqualTo(secret);

        authRequest(token)
                .delete("/orgadmin/webhooks/" + endpointId)
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        authRequest(token)
                .get("/orgadmin/webhooks")
                .then()
                .body("data", hasSize(0));
    }

    @Test
    void shouldRejectInvalidUrlOrUnsupportedEvent() {
        createUserWithOrganization(10L, "orgadmin2", "123456", "orgadmin2@example.com", 10L, 10L, "ORG_ADMIN");
        String token = loginAs("orgadmin2", "123456");

        authRequest(token)
                .body(Map.of("name", "不安全HTTP", "url", "http://bot.example.com/hook", "events", List.of("project.created")))
                .post("/orgadmin/webhooks")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));

        authRequest(token)
                .body(Map.of(
                        "name", "显式允许HTTP",
                        "url", "http://bot.example.com:8080/hook",
                        "allowHttp", true,
                        "events", List.of("project.created")))
                .post("/orgadmin/webhooks")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.secret", startsWith("whsec_"));

        authRequest(token)
                .get("/orgadmin/webhooks")
                .then()
                .statusCode(200)
                .body("data[0].allowHttp", equalTo(true));

        authRequest(token)
                .body(Map.of("name", "未知事件", "url", "https://bot.example.com/hook", "events", List.of("unknown.event")))
                .post("/orgadmin/webhooks")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    @Test
    void shouldDenyNonAdminAndIsolateAcrossOrganizations() {
        createUserWithOrganization(20L, "adminA", "123456", "a@example.com", 20L, 20L, "ORG_ADMIN");
        createTestUser(21L, "memberA", "123456", "m@example.com");
        createOrganizationMember(21L, 20L, 21L, "USER");
        createUserWithOrganization(22L, "adminB", "123456", "b@example.com", 22L, 21L, "ORG_ADMIN");

        String tokenA = loginAs("adminA", "123456");
        String tokenMember = loginAs("memberA", "123456");
        String tokenB = loginAs("adminB", "123456");

        authRequest(tokenMember, 20L)
                .get("/orgadmin/webhooks")
                .then()
                .statusCode(200)
                .body("code", org.hamcrest.Matchers.not(equalTo(ResultCode.SUCCESS.getCode())));

        String endpointId = authRequest(tokenA, 20L)
                .body(Map.of("name", "A端点", "url", "https://bot.example.com/a", "events", List.of("project.created")))
                .post("/orgadmin/webhooks")
                .then()
                .log().ifValidationFails()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .extract().path("data.id").toString();

        authRequest(tokenB, 21L)
                .delete("/orgadmin/webhooks/" + endpointId)
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.DATA_NOT_EXIT.getCode()));
    }

    @Test
    void shouldEmitDomainEventAndDeliveryLogOnProjectCreateAndSupportReplay() {
        createUserWithOrganization(30L, "creator30", "123456", "c30@example.com", 30L, 30L, "ORG_ADMIN");
        String token = loginAs("creator30", "123456");

        jdbcTemplate.update("""
                INSERT INTO project_type (id, org_id, name, priority, status, creator_id)
                VALUES (300, 30, '漫画', 0, 1, 30)
                """);
        java.nio.file.Path coverPath = java.nio.file.Path.of(
                System.getProperty("java.io.tmpdir"), "longlian-oa-test", "org/30/cover.png");
        byte[] pngBytes;
        try {
            java.nio.file.Files.createDirectories(coverPath.getParent());
            java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_RGB);
            java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(img, "png", baos);
            pngBytes = baos.toByteArray();
            java.nio.file.Files.write(coverPath, pngBytes);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        jdbcTemplate.update("""
                INSERT INTO resource (id, org_id, creator_id, biz_type, biz_id, file_name, file_ext, file_mime, file_size, storage_type, storage_key, process_status)
                VALUES (301, 30, 30, 'cover', 0, 'cover.png', 'png', 'image/png', ?, 1, 'org/30/cover.png', 0)
                """, pngBytes.length);

        authRequest(token, 30L)
                .body(Map.of("name", "企划监听", "url", "https://bot.example.com/p", "events", List.of("project.created")))
                .post("/orgadmin/webhooks")
                .then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        String endpointId = authRequest(token, 30L)
                .get("/orgadmin/webhooks")
                .then()
                .extract().path("data[0].id").toString();

        authRequest(token, 30L)
                .body(Map.of(
                        "title", "测试企划",
                        "alias", "test-project",
                        "typeId", "300",
                        "metadata", "{\"tags\":[]}",
                        "description", "测试简介",
                        "coverFileId", "301"))
                .post("/app/projects")
                .then()
                .log().ifValidationFails()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        String deliveryId = authRequest(token, 30L)
                .get("/orgadmin/webhooks/" + endpointId + "/deliveries")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.total", equalTo(1))
                .body("data.list[0].eventType", equalTo("project.created"))
                .body("data.list[0].status", equalTo("PENDING"))
                .body("data.list[0].payload", containsString("\"projectType\":{\"id\":\"300\",\"name\":\"漫画\"}"))
                .body("data.list[0].eventId", notNullValue())
                .extract().path("data.list[0].id").toString();

        jdbcTemplate.update("UPDATE webhook_delivery SET status = 4 WHERE id = ?", Long.parseLong(deliveryId));
        jdbcTemplate.update("UPDATE outbox_message SET status = 4 WHERE dedupe_key = ?", deliveryId);

        authRequest(token, 30L)
                .post("/orgadmin/webhooks/deliveries/" + deliveryId + "/replay")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        Integer deliveryStatus = jdbcTemplate.queryForObject(
                "SELECT status FROM webhook_delivery WHERE id = ?", Integer.class, Long.parseLong(deliveryId));
        assertThat(deliveryStatus).isEqualTo(1);
    }
}
