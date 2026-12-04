package online.longlian.app.api.concurrency;

import io.restassured.http.ContentType;
import io.restassured.response.Response;
import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.result.ResultCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;

/**
 * 高风险并发与幂等专项测试：验证开放接口同幂等键并发写请求不会重复建资源或触发 500。
 */
class OpenApiIdempotencyConcurrencyApiTest extends BaseApiTest {

    private static final long USER_ID = 30001L;
    private static final long ORG_ID = 31000L;
    private static final long MEMBER_ID = 32000L;

    private String apiKey;

    @BeforeEach
    void createFixture() {
        createUserWithOrganization(USER_ID, "openconc", "123456", "openconc@example.com", MEMBER_ID, ORG_ID, "ORG_USER");
        String token = loginAs("openconc", "123456");
        Response response = authRequest(token)
                .body(Map.of("name", "concurrency-key"))
                .post("/app/openapi-keys");
        response.then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.key", notNullValue());
        apiKey = response.jsonPath().getString("data.key");
    }

    /** 多个线程携带同一 X-Idempotency-Key 并发创建上传资源时，必须无 500 且数据库仅落库 1 条资源与 1 条幂等记录。 */
    @Test
    void shouldCreateSingleResourceUnderConcurrentIdempotentRequests() throws Exception {
        int threads = 8;
        String idempotencyKey = "conc-" + UUID.randomUUID();
        Map<String, Object> body = new HashMap<>();
        body.put("fileName", "并发测试.docx");
        body.put("fileExt", "docx");
        body.put("fileSize", 100L);
        body.put("fileMime", "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        body.put("bizType", "task_submit");

        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<Response>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                Callable<Response> task = () -> {
                    ready.countDown();
                    assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                    return given()
                            .header("X-Api-Key", apiKey)
                            .header("X-Idempotency-Key", idempotencyKey)
                            .contentType(ContentType.JSON)
                            .body(body)
                            .post("/open/v1/files");
                };
                futures.add(pool.submit(task));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            int successCount = 0;
            for (Future<Response> f : futures) {
                Response res = f.get(20, TimeUnit.SECONDS);
                assertThat(res.statusCode()).isLessThan(500);
                if (res.statusCode() == 200 && res.jsonPath().getInt("code") == ResultCode.SUCCESS.getCode()) {
                    successCount++;
                }
            }
            assertThat(successCount).isGreaterThanOrEqualTo(1);
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(5, TimeUnit.SECONDS);
        }

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM resource WHERE org_id = ? AND file_name = '并发测试.docx'",
                Integer.class, ORG_ID))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM idempotency_record WHERE idempotency_key = ?",
                Integer.class, idempotencyKey))
                .isEqualTo(1);
    }
}
