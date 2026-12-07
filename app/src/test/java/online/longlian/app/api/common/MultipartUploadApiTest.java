package online.longlian.app.api.common;

import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.ResourceMapper;
import online.longlian.app.pojo.dto.common.CreateFileReqDTO;
import online.longlian.app.pojo.dto.common.MultipartAbortReqDTO;
import online.longlian.app.pojo.dto.common.MultipartPartUrlsReqDTO;
import online.longlian.app.pojo.entity.Resource;
import online.longlian.common.enumeration.FileProcessStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

/** 分块上传接口参数校验、LOCAL 自动回退与权限边界 API 测试。 */
class MultipartUploadApiTest extends BaseApiTest {

    @Autowired
    private ResourceMapper resourceMapper;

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

        // 空白 eTag 应被 Bean Validation 拦截并返回分块 ETag 不能为空；原始前端 JSON 报文（parts[].eTag）应正常通过校验
        authRequest(token)
                .body("{\"fileId\":\"999999\",\"uploadId\":\"up-missing\",\"parts\":[{\"partNumber\":1,\"eTag\":\"\"}]}")
                .post("/common/file/multipart/complete")
                .then()
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()))
                .body("msg", equalTo("分块 ETag 不能为空"));
        authRequest(token)
                .body("{\"fileId\":\"999999\",\"uploadId\":\"up-missing\",\"parts\":[{\"partNumber\":1,\"eTag\":\"\\\"e1\\\"\"}]}")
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

    @Test
    void shouldTransitionPendingResourceViaMapperForMultipartCompleteAndAbort() {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");
        CreateFileReqDTO request = new CreateFileReqDTO(
                "archive.zip", "zip", 20L * 1024 * 1024, "application/zip", "task_submit");

        String uploadedIdStr = authRequest(token).body(request).post("/common/file/multipart/init").then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .extract().path("data.fileId");
        String abortedIdStr = authRequest(token).body(request).post("/common/file/multipart/init").then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .extract().path("data.fileId");

        LocalDateTime now = testNow();
        long uploadedId = Long.parseLong(uploadedIdStr);
        long abortedId = Long.parseLong(abortedIdStr);

        assertThat(resourceMapper.markUploadedIfPending(uploadedId, 1L, 1L, now)).isEqualTo(1);
        Resource uploaded = resourceMapper.selectById(uploadedId);
        assertThat(uploaded.getProcessStatus()).isEqualTo(FileProcessStatus.Uploaded);

        assertThat(resourceMapper.markAbortedIfPending(abortedId, 1L, 1L, now)).isEqualTo(1);
        Resource aborted = resourceMapper.selectById(abortedId);
        assertThat(aborted.getProcessStatus()).isEqualTo(FileProcessStatus.Deprecated);
        assertThat(aborted.getStorageCleanedAt()).isNotNull();
    }
}
