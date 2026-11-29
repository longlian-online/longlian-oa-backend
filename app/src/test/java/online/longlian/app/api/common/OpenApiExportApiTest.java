package online.longlian.app.api.common;

import online.longlian.app.api.BaseApiTest;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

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

        Path output = Path.of(System.getProperty("openapi.output", DEFAULT_OUTPUT));
        Path parent = output.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(output, body, StandardCharsets.UTF_8);
    }
}
