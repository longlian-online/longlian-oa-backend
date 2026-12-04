package online.longlian.app.api.common;

import online.longlian.app.api.BaseApiTest;
import online.longlian.app.common.properties.StorageProperties;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.pojo.bo.common.LocalFileReadParamsBO;
import online.longlian.app.pojo.bo.common.LocalFileWriteParamsBO;
import online.longlian.app.pojo.dto.common.CreateFileReqDTO;
import online.longlian.app.infra.storage.LocalFileUrlSigner;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.common.enumeration.FileProcessStatus;
import online.longlian.app.infra.storage.LocalStorageService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;

@TestPropertySource(properties = {
        "storage.type=LOCAL",
        "longlian.server-url=",
        "storage.presigned-url-ttl-seconds=120",
        "storage.cdn.url-prefix=http://localhost",
        "storage.cdn.auth-key=test-cdn-key",
        "storage.local.directory=${java.io.tmpdir}/longlian-oa-test-local-read"
})
class LocalFileReadApiTest extends BaseApiTest {
    @Autowired private ResourceService resources;
    @Autowired private LocalStorageService localStorage;
    @Autowired private StorageProperties properties;
    @Autowired private LocalFileUrlSigner signer;

    @BeforeEach
    void resetLocalStorageDirectory() throws Exception {
        cleanFiles();
    }

    /** 业务接口返回的授权链接无需 Authorization 请求头即可读取图片。 */
    @Test
    void shouldReadAvatarUsingSignedBusinessUrl() {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        createFile();
        jdbcTemplate.update("UPDATE `user` SET avatar_file_id = 1 WHERE id = 1");
        String token = loginAs("user", "123456");
        String url = userRequest(token).get("/app/user/").then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode())).extract().path("data.avatarUrl");
        assertThat(url).contains("expires=", "signature=");
        byte[] content = request().urlEncodingEnabled(false).get(url).then().statusCode(200).extract().asByteArray();
        assertThat(content).containsExactly(7);
    }

    /** 创建上传返回的本地预签名链接使用统一配置的有效期。 */
    @Test
    void shouldUseConfiguredPresignedUrlTtlForLocalUpload() {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");
        long before = Instant.now().getEpochSecond();

        LocalUpload upload = createLocalUpload(token, 1L);
        long expires = Long.parseLong(UriComponentsBuilder.fromUriString(upload.uploadUrl())
                .build().getQueryParams().getFirst("expires"));

        assertThat(properties.getPresignedUrlTtlSeconds()).isEqualTo(120);
        assertThat(expires).isBetween(before + properties.getPresignedUrlTtlSeconds(),
                Instant.now().getEpochSecond() + properties.getPresignedUrlTtlSeconds());
    }

    /** 仅知道存储 key 不能直接获得文件读取权限。 */
    @Test
    void shouldRejectUnsignedRead() {
        createFile();
        request().queryParam("key", "avatar/1.png").get("/common/file/local").then()
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    /** 一个资源的签名不能读取其他资源，也不能跨组织读取文件。 */
    @Test
    void shouldRejectCrossResourceRead() {
        LocalFileReadParamsBO signed = signer.sign("avatar/1.png");
        request().queryParam("key", "avatar/2.png").queryParam("expires", signed.expires())
                .queryParam("signature", signed.signature()).get("/common/file/local").then()
                .body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));
    }

    /** 修改过期时间会使签名失效，已过期的链接同样必须拒绝。 */
    @Test
    void shouldRejectInvalidExpiryAndSignature() {
        createFile();
        LocalFileReadParamsBO signed = signer.sign("avatar/1.png");
        for (long expires : new long[]{1L, signed.expires() + 1}) {
            request().queryParam("key", signed.key()).queryParam("expires", expires)
                    .queryParam("signature", signed.signature()).get("/common/file/local").then()
                    .body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));
        }
    }

    /** 有效签名不能恢复已删除的资源元数据。 */
    @Test
    void shouldRejectMissingResource() {
        LocalFileReadParamsBO signed = signer.sign("avatar/1.png");
        request().queryParam("key", signed.key()).queryParam("expires", signed.expires())
                .queryParam("signature", signed.signature()).get("/common/file/local").then()
                .body("code", equalTo(ResultCode.DATA_NOT_EXIT.getCode()));
    }

    /** 只写盘，不激活。 */
    @Test
    void shouldUploadValidLocalImageSuccessfully() throws IOException {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");
        byte[] png = createPng();
        LocalUpload created = createLocalUpload(token, png.length);

        putSignedUpload(created.uploadUrl(), png)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        Integer processStatus = jdbcTemplate.queryForObject(
                "SELECT process_status FROM resource WHERE storage_key = ?", Integer.class, created.key());
        assertThat(processStatus).isZero();
        Long unboundBizId = jdbcTemplate.queryForObject(
                "SELECT biz_id FROM resource WHERE storage_key = ?", Long.class, created.key());
        assertThat(unboundBizId).isZero();
        assertThat(Files.readAllBytes(Path.of(properties.getLocal().getDirectory()).resolve(created.key()))).isEqualTo(png);
    }

    /** 未完成上传的资源不能替换业务引用，上传后可用同一 fileId 重试绑定。 */
    @Test
    void shouldKeepPendingResourceWhenBindingBeforeUpload() throws IOException {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");
        byte[] png = createPng();
        LocalUpload created = createLocalUpload(token, png.length);

        userRequest(token).body(Map.of("nickname", "user", "avatarFileId", created.fileId()))
                .put("/app/user/").then()
                .body("code", equalTo(ResultCode.OPERATION_FAIL.getCode()));
        Integer pendingStatus = jdbcTemplate.queryForObject(
                "SELECT process_status FROM resource WHERE storage_key = ?", Integer.class, created.key());
        assertThat(pendingStatus).isEqualTo(FileProcessStatus.Pending.getCode());

        putSignedUpload(created.uploadUrl(), png)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));
        userRequest(token).body(Map.of("nickname", "user", "avatarFileId", created.fileId()))
                .put("/app/user/").then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        Integer activatedStatus = jdbcTemplate.queryForObject(
                "SELECT process_status FROM resource WHERE storage_key = ?", Integer.class, created.key());
        assertThat(activatedStatus).isEqualTo(FileProcessStatus.Activated.getCode());
    }

    /** 声明为图片但内容无法解码时拒绝上传，并保留待上传状态。 */
    @Test
    void shouldRejectFakeLocalImage() {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");
        byte[] content = "not-an-image".getBytes(StandardCharsets.UTF_8);
        LocalUpload created = createLocalUpload(token, content.length);

        putSignedUpload(created.uploadUrl(), content)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));

        Integer processStatus = jdbcTemplate.queryForObject(
                "SELECT process_status FROM resource WHERE storage_key = ?", Integer.class, created.key());
        assertThat(processStatus).isZero();
        assertThat(Path.of(properties.getLocal().getDirectory()).resolve(created.key())).doesNotExist();
    }

    /** 已完成的本地文件不能使用同一存储 key 再次覆盖。 */
    @Test
    void shouldRejectRepeatedLocalUpload() throws IOException {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");
        byte[] png = createPng();
        LocalUpload created = createLocalUpload(token, png.length);
        putSignedUpload(created.uploadUrl(), png)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        putSignedUpload(created.uploadUrl(), png)
                .body("code", equalTo(ResultCode.OPERATION_FAIL.getCode()));

        assertThat(Files.readAllBytes(Path.of(properties.getLocal().getDirectory()).resolve(created.key()))).isEqualTo(png);
    }

    /** 请求体大小与创建上传时声明的大小不一致时拒绝保存。 */
    @Test
    void shouldRejectLocalUploadWithMismatchedSize() throws IOException {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");
        byte[] png = createPng();
        LocalUpload created = createLocalUpload(token, png.length + 1L);

        putSignedUpload(created.uploadUrl(), png)
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));

        assertThat(Path.of(properties.getLocal().getDirectory()).resolve(created.key())).doesNotExist();
    }

    /** 不登录且缺少签名参数时不能上传。 */
    @Test
    void shouldRejectLocalUploadWithoutAuthentication() {
        request().contentType("application/octet-stream").queryParam("key", "avatar/1.png")
                .body(new byte[]{1}).put("/common/file/local").then()
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    /** 只写盘，不激活。登录只用于创建上传；随后无 token 即可 PUT 签名地址。 */
    @Test
    void shouldUploadLocalFileUsingSignedUrlWithoutLogin() throws IOException {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");
        byte[] png = createPng();
        LocalUpload created = createLocalUpload(token, png.length);

        putSignedUpload(created.uploadUrl(), png)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        Integer processStatus = jdbcTemplate.queryForObject(
                "SELECT process_status FROM resource WHERE storage_key = ?", Integer.class, created.key());
        assertThat(processStatus).isZero();
        assertThat(Files.readAllBytes(Path.of(properties.getLocal().getDirectory()).resolve(created.key()))).isEqualTo(png);
    }

    /** PUT 后、绑定前，读域签名不能读取 Pending 资源。 */
    @Test
    void shouldRejectReadBeforeResourceBound() throws IOException {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");
        byte[] png = createPng();
        LocalUpload created = createLocalUpload(token, png.length);
        putSignedUpload(created.uploadUrl(), png)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        LocalFileReadParamsBO read = signer.sign(created.key());
        String readUrl = "/common/file/local?key="
                + UriUtils.encodeQueryParam(created.key(), StandardCharsets.UTF_8)
                + "&expires=" + read.expires()
                + "&signature=" + read.signature();

        request().urlEncodingEnabled(false).get(readUrl).then()
                .body("code", equalTo(ResultCode.DATA_NOT_EXIT.getCode()));
    }

    /** 替换后的头像作为历史数据保留，不进入物理回收。 */
    @Test
    void shouldPreserveReplacedUserAvatarAsHistory() throws IOException {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");
        byte[] png = createPng();
        LocalUpload created = createLocalUpload(token, png.length);
        putSignedUpload(created.uploadUrl(), png)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        Integer processStatus = jdbcTemplate.queryForObject(
                "SELECT process_status FROM resource WHERE storage_key = ?", Integer.class, created.key());
        Long unboundBizId = jdbcTemplate.queryForObject(
                "SELECT biz_id FROM resource WHERE storage_key = ?", Long.class, created.key());
        assertThat(processStatus).isZero();
        assertThat(unboundBizId).isZero();

        userRequest(token)
                .body(Map.of("nickname", "user", "avatarFileId", created.fileId()))
                .put("/app/user/")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        String oldAvatarUrl = userRequest(token).get("/app/user/").then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode())).extract().path("data.avatarUrl");
        LocalUpload replacement = createLocalUpload(token, png.length);
        putSignedUpload(replacement.uploadUrl(), png)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        userRequest(token)
                .body(Map.of("nickname", "user", "avatarFileId", replacement.fileId()))
                .put("/app/user/")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        Integer oldStatus = jdbcTemplate.queryForObject(
                "SELECT process_status FROM resource WHERE storage_key = ?", Integer.class, created.key());
        Integer replacementStatus = jdbcTemplate.queryForObject(
                "SELECT process_status FROM resource WHERE storage_key = ?", Integer.class, replacement.key());
        Long replacementBizId = jdbcTemplate.queryForObject(
                "SELECT biz_id FROM resource WHERE storage_key = ?", Long.class, replacement.key());
        assertThat(oldStatus).isEqualTo(FileProcessStatus.Activated.getCode());
        assertThat(replacementStatus).isEqualTo(FileProcessStatus.Activated.getCode());
        assertThat(replacementBizId).isEqualTo(1L);
        jdbcTemplate.update("UPDATE resource SET created_at = ? WHERE id IN (?, ?)",
                testNow().minusDays(30), created.fileId(), replacement.fileId());

        createAdmin(2L, "resource_cleanup_admin", "123456", "root");
        String adminToken = adminLoginAs("resource_cleanup_admin", "123456");
        authRequest(adminToken)
                .body("{}")
                .post("/admin/scheduled-tasks/resource-cleanup/trigger")
                .then()
                .statusCode(200)
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));
        assertThat(Path.of(properties.getLocal().getDirectory()).resolve(created.key())).exists();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT storage_cleaned_at FROM resource WHERE storage_key = ?", Object.class, created.key()))
                .isNull();

        LocalFileReadParamsBO read = signer.sign(replacement.key());
        byte[] content = request().queryParam("key", read.key()).queryParam("expires", read.expires())
                .queryParam("signature", read.signature()).get("/common/file/local").then()
                .statusCode(200).extract().asByteArray();
        assertThat(content).isEqualTo(png);
    }

    @Test
    void shouldCleanupExpiredUnboundUploadsAndPreserveRecentUploads() throws IOException {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");
        byte[] png = createPng();
        LocalUpload pending = createLocalUpload(token, png.length);
        LocalUpload uploaded = createLocalUpload(token, png.length);
        LocalUpload recent = createLocalUpload(token, png.length);
        for (LocalUpload upload : new LocalUpload[]{pending, uploaded, recent}) {
            putSignedUpload(upload.uploadUrl(), png)
                    .body("code", equalTo(ResultCode.SUCCESS.getCode()));
        }
        jdbcTemplate.update("UPDATE resource SET created_at = ? WHERE id IN (?, ?)",
                testNow().minusHours(25), pending.fileId(), uploaded.fileId());
        jdbcTemplate.update("UPDATE resource SET process_status = ? WHERE id = ?",
                FileProcessStatus.Uploaded.getCode(), uploaded.fileId());
        jdbcTemplate.update("UPDATE resource SET created_at = ? WHERE id = ?",
                testNow().minusHours(23), recent.fileId());

        createAdmin(2L, "cleanup_admin", "123456", "root");
        String adminToken = adminLoginAs("cleanup_admin", "123456");
        authRequest(adminToken).body("{}")
                .post("/admin/scheduled-tasks/resource-cleanup/trigger").then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));

        Path root = Path.of(properties.getLocal().getDirectory());
        for (LocalUpload expired : new LocalUpload[]{pending, uploaded}) {
            assertThat(root.resolve(expired.key())).doesNotExist();
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT storage_cleaned_at FROM resource WHERE id = ?", Object.class, expired.fileId()))
                    .isNotNull();
        }
        assertThat(root.resolve(recent.key())).exists();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT storage_cleaned_at FROM resource WHERE id = ?", Object.class, recent.fileId()))
                .isNull();

        userRequest(token).body(Map.of("nickname", "user", "avatarFileId", pending.fileId()))
                .put("/app/user/").then()
                .body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));
    }

    /** 读取签名不能授权上传。 */
    @Test
    void shouldRejectReadSignatureOnLocalUpload() throws IOException {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");
        byte[] png = createPng();
        LocalUpload created = createLocalUpload(token, png.length);
        LocalFileReadParamsBO read = signer.sign(created.key());
        String readSignedUrl = "/common/file/local?key="
                + UriUtils.encodeQueryParam(created.key(), StandardCharsets.UTF_8)
                + "&expires=" + read.expires()
                + "&signature=" + read.signature();

        putSignedUpload(readSignedUrl, png)
                .body("code", equalTo(ResultCode.UNAUTHORIZED_OPERATION.getCode()));
    }

    /** 文件大小必须为正数，避免创建永远无法完成的上传记录。 */
    @Test
    void shouldRejectCreateLocalUploadWithZeroSize() {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");
        CreateFileReqDTO request = new CreateFileReqDTO(
                "avatar.png", "png", 0L, "image/png", "avatar");

        authRequest(token).body(request).post("/common/file/upload").then()
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"cover", "thumbnail"})
    void shouldAcceptProjectImageAtTenMegabytes(String bizType) {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");
        CreateFileReqDTO image = new CreateFileReqDTO(
                "image.avif", "avif", 10L * 1024 * 1024, "image/avif", bizType);

        authRequest(token).body(image).post("/common/file/upload").then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM resource", Long.class)).isEqualTo(1L);
    }

    @ParameterizedTest
    @ValueSource(strings = {"cover", "thumbnail"})
    void shouldRejectProjectImageAboveTenMegabytesWithoutCreatingResource(String bizType) {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");
        CreateFileReqDTO image = new CreateFileReqDTO(
                "image.webp", "webp", 10L * 1024 * 1024 + 1, "image/webp", bizType);

        authRequest(token).body(image).post("/common/file/upload").then()
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM resource", Long.class)).isZero();
    }

    @ParameterizedTest
    @CsvSource({
            "zip, application/zip",
            "rar, application/vnd.rar",
            "7z, application/x-7z-compressed",
            "ZIP, application/zip"
    })
    void shouldAcceptArchiveAtFiveHundredMegabytes(String ext, String mime) {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");
        CreateFileReqDTO archive = new CreateFileReqDTO(
                "pack." + ext, ext, 500L * 1024 * 1024, mime, "task_submit");

        authRequest(token).body(archive).post("/common/file/upload").then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM resource", Long.class)).isEqualTo(1L);
    }

    @ParameterizedTest
    @ValueSource(strings = {"zip", "rar", "7z"})
    void shouldRejectArchiveAboveFiveHundredMegabytesWithoutCreatingResource(String ext) {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");
        CreateFileReqDTO archive = new CreateFileReqDTO(
                "pack." + ext, ext, 500L * 1024 * 1024 + 1, "application/zip", "task_submit");

        authRequest(token).body(archive).post("/common/file/upload").then()
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()))
                .body("msg", containsString("文件大小不能超过500MB"));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM resource", Long.class)).isZero();
    }

    @Test
    void shouldAcceptPlainAttachmentAtFiftyMegabytes() {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");
        CreateFileReqDTO document = new CreateFileReqDTO(
                "notes.pdf", "pdf", 50L * 1024 * 1024, "application/pdf", "task_submit");

        authRequest(token).body(document).post("/common/file/upload").then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM resource", Long.class)).isEqualTo(1L);
    }

    @Test
    void shouldRejectPlainAttachmentAboveFiftyMegabytesWithoutCreatingResource() {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");
        CreateFileReqDTO document = new CreateFileReqDTO(
                "notes.pdf", "pdf", 50L * 1024 * 1024 + 1, "application/pdf", "task_submit");

        authRequest(token).body(document).post("/common/file/upload").then()
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()))
                .body("msg", containsString("文件大小不能超过50MB"));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM resource", Long.class)).isZero();
    }

    @ParameterizedTest
    @CsvSource({
            "clip.mp4, mp4, video/mp4, task_submit",
            "clip.webm, webm, video/webm, project_attachment",
            "voice.mp3, mp3, audio/mpeg, task_submit",
            "voice.wav, wav, audio/wav, project_attachment",
            "voice.m4a, m4a, audio/mp4, task_submit"
    })
    void shouldAcceptVideoAttachmentAtFiftyMegabytes(String fileName, String ext, String mime, String bizType) {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");
        CreateFileReqDTO video = new CreateFileReqDTO(
                fileName, ext, 50L * 1024 * 1024, mime, bizType);

        authRequest(token).body(video).post("/common/file/upload").then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM resource", Long.class)).isEqualTo(1L);
    }

    @Test
    void shouldRejectUnsupportedVideoContainerWithoutCreatingResource() {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");
        CreateFileReqDTO video = new CreateFileReqDTO(
                "clip.mov", "mov", 1024L, "video/quicktime", "task_submit");

        authRequest(token).body(video).post("/common/file/upload").then()
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()))
                .body("msg", containsString("不支持的文件类型"));
        CreateFileReqDTO midi = new CreateFileReqDTO(
                "score.mid", "mid", 1024L, "audio/midi", "task_submit");

        authRequest(token).body(midi).post("/common/file/upload").then()
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()))
                .body("msg", containsString("不支持的文件类型"));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM resource", Long.class)).isZero();
    }

    @Test
    void shouldRejectAvatarVideoWithoutCreatingResource() {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");
        CreateFileReqDTO video = new CreateFileReqDTO(
                "avatar.mp4", "mp4", 1024L, "video/mp4", "avatar");

        authRequest(token).body(video).post("/common/file/upload").then()
                .body("code", equalTo(ResultCode.PARAM_ERROR.getCode()))
                .body("msg", containsString("只能上传图片"));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM resource", Long.class)).isZero();
    }

    @Test
    void shouldAcceptArchiveAboveOrdinaryLimit() {
        createUserWithOrganization(1L, "user", "123456", "user@example.com", 1L, 1L, "ORG_USER");
        String token = loginAs("user", "123456");
        CreateFileReqDTO archive = new CreateFileReqDTO(
                "pack.zip", "zip", 50L * 1024 * 1024 + 1, "application/zip", "task_submit");

        authRequest(token).body(archive).post("/common/file/upload").then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM resource", Long.class)).isEqualTo(1L);
    }

    private void createFile() {
        createResource(1L, 1L, 1L);
        // 数据库在每个用例前清空，固定 key 的本地文件也需同步清理以保持测试隔离。
        localStorage.delete("avatar/1.png");
        localStorage.upload(LocalFileWriteParamsBO.builder()
                .storageKey("avatar/1.png")
                .content(new ByteArrayInputStream(new byte[]{7}))
                .expectedSize(1L)
                .build());
    }

    private LocalUpload createLocalUpload(String token, long fileSize) {
        CreateFileReqDTO request = new CreateFileReqDTO(
                "avatar.png", "png", fileSize, "image/png", "avatar");
        var response = authRequest(token).body(request).post("/common/file/upload").then()
                .body("code", equalTo(ResultCode.SUCCESS.getCode()))
                .extract();
        String uploadUrl = response.path("data.uploadUrl");
        assertThat(uploadUrl).contains("expires=", "signature=");
        return new LocalUpload(response.path("data.fileId"), response.path("data.key"), uploadUrl);
    }


    private io.restassured.response.ValidatableResponse putSignedUpload(String uploadUrl, byte[] body) {
        return request().urlEncodingEnabled(false)
                .contentType("application/octet-stream")
                .body(body)
                .put(uploadUrl)
                .then();
    }

    private byte[] createPng() throws IOException {
        BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }

    @AfterAll
    void cleanFiles() throws Exception {
        Path root = Path.of(properties.getLocal().getDirectory());
        if (!Files.exists(root)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }

    private record LocalUpload(String fileId, String key, String uploadUrl) {
    }
}
