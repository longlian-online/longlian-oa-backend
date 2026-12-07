package online.longlian.app.api.common;

import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.pojo.dto.common.CreateFileReqDTO;
import online.longlian.app.pojo.dto.common.MultipartAbortReqDTO;
import online.longlian.app.pojo.dto.common.MultipartCompleteReqDTO;
import online.longlian.app.pojo.dto.common.MultipartPartUrlsReqDTO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

/** 分块上传接口参数校验、LOCAL 自动回退与权限边界 API 测试。 */
class MultipartUploadApiTest extends BaseApiTest {

    @Test
    void shouldFallbackToSingleModeUnderLocalStorage() {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");
        CreateFileReqDTO request = new CreateFileReqDTO(
                "archive.zip", "zip", 20L * 1024 * 1024, "application/zip", "task_submit");

        authRequest(token).body(request).post("/common/file/multipart/init").then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .body("data.mode", equalTo("SINGLE"))
                .body("data.fileId", notNullValue())
                .body("data.uploadUrl", notNullValue())
                .body("data.uploadId", nullValue());
    }

    @Test
    void shouldRejectInvalidParamsAndExpiredSessions() {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");

        // 空分块列表应被 Bean Validation 拦截
        authRequest(token)
                .body(new MultipartPartUrlsReqDTO(1L, "up-1", List.of()))
                .post("/common/file/multipart/part-urls")
                .then()
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));

        // 会话不存在时签发分块 URL 应返回操作失败
        authRequest(token)
                .body(new MultipartPartUrlsReqDTO(999999L, "up-missing", List.of(1)))
                .post("/common/file/multipart/part-urls")
                .then()
                .body("code", equalTo(ResultCode.OPERATION_FAIL.getCode()));

        // 会话不存在时完成分块应返回操作失败
        authRequest(token)
                .body(new MultipartCompleteReqDTO(
                        999999L, "up-missing", List.of(new MultipartCompleteReqDTO.CompletedPartDTO(1, "\"e1\""))))
                .post("/common/file/multipart/complete")
                .then()
                .body("code", equalTo(ResultCode.OPERATION_FAIL.getCode()));

        // 不存在的资源中止上传应返回无权操作
        authRequest(token)
                .body(new MultipartAbortReqDTO(999999L, "up-missing"))
                .post("/common/file/multipart/abort")
                .then()
                .body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));
    }
}
