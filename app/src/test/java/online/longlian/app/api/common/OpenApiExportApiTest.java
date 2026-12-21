package online.longlian.app.api.common;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import online.longlian.app.api.BaseApiTest;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.startsWith;

@TestPropertySource(properties = {
        "springdoc.api-docs.enabled=true",
        "springdoc.swagger-ui.enabled=true",
        "longlian.server-url=https://api.test.longlian.online"
})
class OpenApiExportApiTest extends BaseApiTest {

    private static final String DEFAULT_OUTPUT = "target/openapi.json";
    private static final String DEFAULT_OPEN_OUTPUT = "target/openapi-open.json";

    /** 导出当前分支的 OpenAPI 3 契约快照，供 CI 契约 Diff 门禁比对。 */
    @Test
    void shouldExportOpenApiSpec() throws IOException {
        String body = request()
                .get("/v3/api-docs")
                .then()
                .statusCode(200)
                .body("openapi", startsWith("3."))
                .body("paths", aMapWithSize(greaterThan(0)))
                .extract()
                .asString();

        writeSpec(System.getProperty("openapi.output", DEFAULT_OUTPUT), body);
    }

    /** 单独导出「开放接口」分组契约，并校验关键端点、幂等请求头与写接口响应 Schema 完整性。 */
    @Test
    void shouldExportOpenApiGroupSpecWithCompleteContracts() throws IOException {
        String body = request()
                .get("/v3/api-docs/开放接口")
                .then()
                .statusCode(200)
                .body("openapi", startsWith("3."))
                .body("paths", aMapWithSize(greaterThan(0)))
                .extract()
                .asString();

        assertThat(body)
                .contains("/open/v1/me")
                .contains("/open/v1/members")
                .contains("/open/v1/base-tasks")
                .contains("/open/v1/my-submissions")
                .contains("/open/v1/task-templates")
                .contains("/open/v1/workshop/blockers")
                .contains("/open/v1/notifications")
                .contains("/open/v1/files/multipart/init")
                .contains("X-Idempotency-Key")
                .contains("OpenTaskClaimVO")
                .contains("OpenTaskSubmitVO")
                .contains("OpenFileCreateVO")
                .contains("OpenResourceCreatedVO")
                .contains("XApiKey")
                .doesNotContain("\"Authorization\"")
                .doesNotContain("龙联");

        JsonNode root = new ObjectMapper().readTree(body);
        JsonNode schemas = root.path("components").path("schemas");
        JsonNode scopeSchema = schemas.path("OpenWorkshopBlockerListDTO").path("properties").path("scope");
        assertThat(scopeSchema.path("default").asText()).isEqualTo("MINE");
        assertThat(scopeSchema.path("enum")).extracting(JsonNode::asText).containsExactly("MINE", "ORG");
        assertThat(schemas.path("OpenMeVO").path("properties").has("hasPlanningOverride")).isTrue();
        assertThat(schemas.path("OpenProjectVO").path("properties").has("canManage")).isTrue();
        assertThat(schemas.path("OpenProjectDetailVO").path("properties").has("canManage")).isTrue();
        assertThat(schemas.path("OpenWorkshopBlockerPageVO").path("properties").has("canViewOrg")).isTrue();
        assertThat(schemas.path("ProjectVO").path("properties").has("mine")).isTrue();

        writeSpec(System.getProperty("openapi.open.output", DEFAULT_OPEN_OUTPUT), body);
    }

    private void writeSpec(String targetPath, String body) throws IOException {
        Path output = Path.of(targetPath);
        Path parent = output.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(output, body, StandardCharsets.UTF_8);
    }
}
