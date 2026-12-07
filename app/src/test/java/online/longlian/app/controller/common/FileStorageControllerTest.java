package online.longlian.app.controller.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import online.longlian.app.common.config.JacksonConfig;
import online.longlian.app.common.properties.StorageProperties;
import online.longlian.app.common.resolver.SessionContext;
import online.longlian.app.pojo.bo.common.LocalFileReadParamsBO;
import online.longlian.app.pojo.bo.common.LocalFileReadResultBO;
import online.longlian.app.pojo.bo.common.ResourceCreateResultBO;
import online.longlian.app.pojo.dto.common.CreateFileReqDTO;
import online.longlian.app.pojo.dto.common.LocalFileReadDTO;
import online.longlian.app.pojo.vo.common.ResourceCreateVO;
import online.longlian.app.infra.storage.LocalFileIngress;
import online.longlian.app.infra.storage.MultipartUploadService;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.app.pojo.bo.common.MultipartPartUrlResultBO;
import online.longlian.app.pojo.bo.common.MultipartUploadInitResultBO;
import online.longlian.app.pojo.dto.common.MultipartAbortReqDTO;
import online.longlian.app.pojo.dto.common.MultipartCompleteReqDTO;
import online.longlian.app.pojo.dto.common.MultipartPartUrlsReqDTO;
import online.longlian.app.pojo.vo.common.MultipartPartUrlsVO;
import online.longlian.app.pojo.vo.common.MultipartUploadInitVO;
import online.longlian.common.enumeration.StorageType;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FileStorageControllerTest {
    private final ResourceService resources = mock(ResourceService.class);
    private final MultipartUploadService multipartUploadService = mock(MultipartUploadService.class);
    private final LocalFileIngress ingress = mock(LocalFileIngress.class);
    private final StorageProperties storageProperties = new StorageProperties();
    private final Clock clock = Clock.fixed(Instant.ofEpochSecond(1_000L), ZoneOffset.UTC);
    private final FileStorageController controller = new FileStorageController(
            resources, multipartUploadService, ingress, storageProperties, clock);

    @Test
    void shouldReturnResourceForSignedReadRequest() {
        ByteArrayResource resource = new ByteArrayResource(new byte[]{7});
        LocalFileReadDTO dto = signedDto();
        when(ingress.read(anyParams())).thenReturn(new LocalFileReadResultBO(resource, null));

        ResponseEntity<org.springframework.core.io.Resource> response = controller.readLocalFile(dto, null);

        assertThat(response.getBody()).isSameAs(resource);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        verify(ingress).read(new LocalFileReadParamsBO("avatar/1.png", 1_000L, "a".repeat(64)));
    }

    /** CDN 回源响应只在剩余鉴权期内允许浏览器复用本地缓存。 */
    @Test
    void shouldCacheCdnLocalReadUntilAuthenticationExpires() {
        StorageProperties.CdnConfig cdn = new StorageProperties.CdnConfig();
        cdn.setEnabled(true);
        cdn.setAuthTtlSeconds(300);
        storageProperties.setCdn(cdn);
        LocalFileReadDTO dto = signedDto();
        dto.setExpires(1_260L);
        when(ingress.read(anyParams())).thenReturn(new LocalFileReadResultBO(new ByteArrayResource(new byte[]{7}), null));

        ResponseEntity<org.springframework.core.io.Resource> response = controller.readLocalFile(dto, 960L);

        assertThat(response.getHeaders().getCacheControl()).contains("max-age=260", "must-revalidate");
    }

    /** 已到 CDN 鉴权边界的回源响应不得被浏览器继续缓存。 */
    @Test
    void shouldNotCacheExpiredCdnLocalRead() {
        StorageProperties.CdnConfig cdn = new StorageProperties.CdnConfig();
        cdn.setEnabled(true);
        cdn.setAuthTtlSeconds(300);
        storageProperties.setCdn(cdn);
        LocalFileReadDTO dto = signedDto();
        dto.setExpires(1_260L);
        when(ingress.read(anyParams())).thenReturn(new LocalFileReadResultBO(new ByteArrayResource(new byte[]{7}), null));

        ResponseEntity<org.springframework.core.io.Resource> response = controller.readLocalFile(dto, 700L);

        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
    }

    /** 附件类资源读取时按原文件名回写 Content-Disposition。 */
    @Test
    void shouldSetContentDispositionWhenPresent() {
        ByteArrayResource resource = new ByteArrayResource(new byte[]{7});
        when(ingress.read(anyParams())).thenReturn(new LocalFileReadResultBO(
                resource, "attachment; filename=\"f.pdf\"; filename*=UTF-8''f.pdf"));

        ResponseEntity<org.springframework.core.io.Resource> response = controller.readLocalFile(signedDto(), null);

        assertThat(response.getHeaders().getFirst("Content-Disposition"))
                .isEqualTo("attachment; filename=\"f.pdf\"; filename*=UTF-8''f.pdf");
    }

    @Test
    void shouldForwardUploadMetadataAndSession() {
        CreateFileReqDTO request = new CreateFileReqDTO("avatar.png", "png", 7L, "image/png", "avatar");
        ResourceCreateResultBO expected = new ResourceCreateResultBO(1L, "upload", "avatar/1.png", StorageType.LOCAL, null);
        when(resources.create(argThat(params -> params.getCreatorId().equals(5L)
                && params.getOrgId().equals(6L)
                && params.getFileName().equals("avatar.png")))).thenReturn(expected);

        ResourceCreateVO result = controller.createFileUpload(request, new SessionContext(5L, 6L));

        assertThat(result.getFileId()).isEqualTo(1L);
        assertThat(result.getUploadUrl()).isEqualTo("upload");
        assertThat(result.getKey()).isEqualTo("avatar/1.png");
        assertThat(result.getStorageType()).isEqualTo(StorageType.LOCAL);
    }

    @Test
    void shouldForwardMultipartUploadEndpoints() {
        SessionContext session = new SessionContext(5L, 6L);
        CreateFileReqDTO initReq = new CreateFileReqDTO("archive.zip", "zip", 20_000_000L, "application/zip", "task_submit");
        when(multipartUploadService.init(argThat(params -> params.getCreatorId().equals(5L)
                && params.getOrgId().equals(6L)
                && params.getFileName().equals("archive.zip"))))
                .thenReturn(new MultipartUploadInitResultBO(
                        MultipartUploadService.MODE_MULTIPART,
                        101L, "task_submit/101.zip", StorageType.COS, "up-1", 5_242_880L, 4, null, null));

        MultipartUploadInitVO initVO = controller.initMultipartUpload(initReq, session);
        assertThat(initVO.getMode()).isEqualTo("MULTIPART");
        assertThat(initVO.getFileId()).isEqualTo(101L);
        assertThat(initVO.getUploadId()).isEqualTo("up-1");
        assertThat(initVO.getPartCount()).isEqualTo(4);

        when(multipartUploadService.signPartUrls(argThat(p -> p.fileId().equals(101L)
                && p.uploadId().equals("up-1") && p.partNumbers().equals(List.of(1, 2)))))
                .thenReturn(List.of(
                        new MultipartPartUrlResultBO(1, "https://cos/1"),
                        new MultipartPartUrlResultBO(2, "https://cos/2")));
        MultipartPartUrlsVO urlsVO = controller.signMultipartPartUrls(
                new MultipartPartUrlsReqDTO(101L, "up-1", List.of(1, 2)), session);
        assertThat(urlsVO.getUrls()).hasSize(2);
        assertThat(urlsVO.getUrls().get(0).getUploadUrl()).isEqualTo("https://cos/1");

        controller.completeMultipartUpload(new MultipartCompleteReqDTO(
                101L, "up-1", List.of(new MultipartCompleteReqDTO.CompletedPartDTO(1, "\"etag1\""))), session);
        verify(multipartUploadService).complete(argThat(p -> p.fileId().equals(101L)
                && p.parts().size() == 1 && p.parts().get(0).eTag().equals("\"etag1\"")));

        controller.abortMultipartUpload(new MultipartAbortReqDTO(101L, "up-1"), session);
        verify(multipartUploadService).abort(argThat(p -> p.fileId().equals(101L) && p.uploadId().equals("up-1")));
    }

    @Test
    void shouldBindCamelCaseETagAndLowercaseAliasInMultipartCompleteRequest() throws Exception {
        ObjectMapper mapper = JacksonConfig.createObjectMapper();

        MultipartCompleteReqDTO fromFrontendJson = mapper.readValue(
                "{\"fileId\":\"101\",\"uploadId\":\"up-1\",\"parts\":[{\"partNumber\":1,\"eTag\":\"\\\"etag-1\\\"\"}]}",
                MultipartCompleteReqDTO.class);
        assertThat(fromFrontendJson.getFileId()).isEqualTo(101L);
        assertThat(fromFrontendJson.getUploadId()).isEqualTo("up-1");
        assertThat(fromFrontendJson.getParts()).singleElement().satisfies(part -> {
            assertThat(part.getPartNumber()).isEqualTo(1);
            assertThat(part.getETag()).isEqualTo("\"etag-1\"");
        });

        MultipartCompleteReqDTO fromAliasJson = mapper.readValue(
                "{\"fileId\":101,\"uploadId\":\"up-1\",\"parts\":[{\"partNumber\":2,\"etag\":\"\\\"etag-2\\\"\"}]}",
                MultipartCompleteReqDTO.class);
        assertThat(fromAliasJson.getParts()).singleElement()
                .extracting(MultipartCompleteReqDTO.CompletedPartDTO::getETag)
                .isEqualTo("\"etag-2\"");

        String serialized = mapper.writeValueAsString(fromFrontendJson.getParts().get(0));
        assertThat(serialized)
                .contains("\"eTag\":\"\\\"etag-1\\\"\"")
                .doesNotContain("\"etag\"")
                .doesNotContainIgnoringCase("eTagPresent");

        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = factory.getValidator();
            assertThat(validator.validate(fromFrontendJson)).isEmpty();
            assertThat(validator.validate(fromAliasJson)).isEmpty();

            MultipartCompleteReqDTO missingETag = mapper.readValue(
                    "{\"fileId\":\"101\",\"uploadId\":\"up-1\",\"parts\":[{\"partNumber\":1},{\"partNumber\":2,\"eTag\":\"   \"}]}",
                    MultipartCompleteReqDTO.class);
            assertThat(validator.validate(missingETag))
                    .extracting(ConstraintViolation::getMessage)
                    .containsExactlyInAnyOrder("分块 ETag 不能为空", "分块 ETag 不能为空");
        }
    }

    @Test
    void shouldFailWhenRequestContentCannotBeRead() throws IOException {
        MockHttpServletRequest request = mock(MockHttpServletRequest.class);
        doThrow(new IOException("read failed")).when(request).getInputStream();

        assertThat(catchThrowable(() -> controller.uploadLocalFile(signedDto(), request)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("无法读取上传内容");
    }

    private static LocalFileReadDTO signedDto() {
        LocalFileReadDTO dto = new LocalFileReadDTO();
        dto.setKey("avatar/1.png");
        dto.setExpires(1_000L);
        dto.setSignature("a".repeat(64));
        return dto;
    }

    private static LocalFileReadParamsBO anyParams() {
        return org.mockito.ArgumentMatchers.any(LocalFileReadParamsBO.class);
    }
}
