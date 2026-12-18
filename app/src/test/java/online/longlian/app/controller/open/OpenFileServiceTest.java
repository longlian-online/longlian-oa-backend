package online.longlian.app.controller.open;

import online.longlian.app.common.constants.OpenApiConstants;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.infra.idempotency.OpenWriteCommandService;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.app.pojo.bo.common.ResourceCreateParamsBO;
import online.longlian.app.pojo.bo.common.ResourceCreateResultBO;
import online.longlian.app.pojo.dto.open.OpenFileCreateDTO;
import online.longlian.app.pojo.vo.open.OpenFileCreateVO;
import online.longlian.common.enumeration.StorageType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OpenFileServiceTest {

    @Mock
    private ResourceService resourceService;

    @Mock
    private OpenWriteCommandService openWriteCommandService;

    private OpenFileService openFileService;

    @BeforeEach
    void setUp() {
        openFileService = new OpenFileService(resourceService);
    }

    @Test
    void shouldCreateUploadWithTaskSubmitBizTypeAndMapToVO() {
        OpenFileCreateDTO dto = new OpenFileCreateDTO();
        dto.setFileName("译稿.txt");
        dto.setFileExt("txt");
        dto.setFileSize(2048L);
        dto.setFileMime("text/plain");
        dto.setBizType("task_submit");
        when(resourceService.create(any(ResourceCreateParamsBO.class))).thenReturn(
                new ResourceCreateResultBO(1001L, "https://upload.test/put", "internal/secret/key",
                        StorageType.COS, "attachment; filename=draft.txt"));

        OpenFileCreateVO vo = openFileService.createUpload(11L, 22L, dto);

        ArgumentCaptor<ResourceCreateParamsBO> captor = ArgumentCaptor.forClass(ResourceCreateParamsBO.class);
        verify(resourceService).create(captor.capture());
        ResourceCreateParamsBO params = captor.getValue();
        assertThat(params.getCreatorId()).isEqualTo(11L);
        assertThat(params.getOrgId()).isEqualTo(22L);
        assertThat(params.getFileName()).isEqualTo("译稿.txt");
        assertThat(params.getFileExt()).isEqualTo("txt");
        assertThat(params.getFileSize()).isEqualTo(2048L);
        assertThat(params.getFileMime()).isEqualTo("text/plain");
        assertThat(params.getBizType()).isEqualTo("task_submit");

        assertThat(vo.getFileId()).isEqualTo(1001L);
        assertThat(vo.getUploadUrl()).isEqualTo("https://upload.test/put");
        assertThat(vo.getStorageType()).isEqualTo(StorageType.COS);
        assertThat(vo.getContentDisposition()).isEqualTo("attachment; filename=draft.txt");
    }

    @Test
    void shouldDelegateThroughOpenFileControllerWithIdempotency() {
        OpenFileController controller = new OpenFileController(openWriteCommandService, openFileService);
        OpenFileCreateDTO dto = new OpenFileCreateDTO();
        dto.setFileName("a.txt");
        dto.setFileExt("txt");
        dto.setFileSize(10L);
        dto.setFileMime("text/plain");
        dto.setBizType("cover");
        when(resourceService.create(any(ResourceCreateParamsBO.class))).thenReturn(
                new ResourceCreateResultBO(2002L, "https://upload.test/2", "k", StorageType.LOCAL, null));
        when(openWriteCommandService.execute(any(), any())).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(1);
            return supplier.get();
        });

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/open/v1/files");
        request.setServletPath("/open/v1/files");
        request.addHeader(OpenApiConstants.IDEMPOTENCY_KEY_HEADER, "idem-file-1");
        request.setAttribute(OpenApiConstants.BODY_HASH_ATTRIBUTE, "hash-1");

        Object result = controller.createUpload(request, new OpenApiPrincipal(5L, 11L, 22L), dto);

        assertThat(result).isInstanceOf(OpenFileCreateVO.class);
        OpenFileCreateVO vo = (OpenFileCreateVO) result;
        assertThat(vo.getFileId()).isEqualTo(2002L);
        assertThat(vo.getContentDisposition()).isNull();
    }

    @Test
    void shouldHandleMultipartInitSignCompleteAndAbortWithoutLeakingStorageKey() {
        online.longlian.app.infra.storage.MultipartUploadService multipartUploadService =
                org.mockito.Mockito.mock(online.longlian.app.infra.storage.MultipartUploadService.class);
        OpenFileService fullService = new OpenFileService(resourceService, multipartUploadService);
        OpenFileController controller = new OpenFileController(openWriteCommandService, fullService);
        when(openWriteCommandService.execute(any(), any())).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(1)).get());

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/open/v1/files/multipart/init");
        request.addHeader(OpenApiConstants.IDEMPOTENCY_KEY_HEADER, "idem-mp-1");
        request.setAttribute(OpenApiConstants.BODY_HASH_ATTRIBUTE, "hash-mp");
        OpenApiPrincipal principal = new OpenApiPrincipal(5L, 11L, 22L);

        OpenFileCreateDTO initDto = new OpenFileCreateDTO();
        initDto.setFileName("big.zip");
        initDto.setFileExt("zip");
        initDto.setFileSize(50_000_000L);
        initDto.setFileMime("application/zip");
        initDto.setBizType("project_attachment");
        when(multipartUploadService.init(any())).thenReturn(
                new online.longlian.app.pojo.bo.common.MultipartUploadInitResultBO(
                        "MULTIPART", 3001L, "internal/key.zip", StorageType.COS,
                        "up-123", 8_388_608L, 6, null, null));

        online.longlian.app.pojo.vo.open.OpenMultipartUploadInitVO initVo =
                (online.longlian.app.pojo.vo.open.OpenMultipartUploadInitVO) controller.initMultipartUpload(
                        request, principal, initDto);
        assertThat(initVo.getMode()).isEqualTo("MULTIPART");
        assertThat(initVo.getFileId()).isEqualTo(3001L);
        assertThat(initVo.getUploadId()).isEqualTo("up-123");
        assertThat(initVo.getPartCount()).isEqualTo(6);

        when(multipartUploadService.signPartUrls(any())).thenReturn(java.util.List.of(
                new online.longlian.app.pojo.bo.common.MultipartPartUrlResultBO(1, "https://cos/part1")));
        online.longlian.app.pojo.dto.open.OpenMultipartPartUrlsDTO partUrlsDto =
                new online.longlian.app.pojo.dto.open.OpenMultipartPartUrlsDTO();
        partUrlsDto.setFileId(3001L);
        partUrlsDto.setUploadId("up-123");
        partUrlsDto.setPartNumbers(java.util.List.of(1));
        online.longlian.app.pojo.vo.open.OpenMultipartPartUrlsVO partUrlsVo =
                (online.longlian.app.pojo.vo.open.OpenMultipartPartUrlsVO) controller.signMultipartPartUrls(
                        request, principal, partUrlsDto);
        assertThat(partUrlsVo.getUrls()).singleElement().satisfies(u -> {
            assertThat(u.getPartNumber()).isEqualTo(1);
            assertThat(u.getUploadUrl()).isEqualTo("https://cos/part1");
        });

        online.longlian.app.pojo.dto.open.OpenMultipartCompleteDTO completeDto =
                new online.longlian.app.pojo.dto.open.OpenMultipartCompleteDTO();
        completeDto.setFileId(3001L);
        completeDto.setUploadId("up-123");
        completeDto.setParts(java.util.List.of(
                new online.longlian.app.pojo.dto.open.OpenMultipartCompleteDTO.CompletedPartDTO(1, "\"etag1\"")));
        assertThat(controller.completeMultipartUpload(request, principal, completeDto)).isNull();
        verify(multipartUploadService).complete(any());

        online.longlian.app.pojo.dto.open.OpenMultipartAbortDTO abortDto =
                new online.longlian.app.pojo.dto.open.OpenMultipartAbortDTO();
        abortDto.setFileId(3001L);
        abortDto.setUploadId("up-123");
        assertThat(controller.abortMultipartUpload(request, principal, abortDto)).isNull();
        verify(multipartUploadService).abort(any());
    }
}
