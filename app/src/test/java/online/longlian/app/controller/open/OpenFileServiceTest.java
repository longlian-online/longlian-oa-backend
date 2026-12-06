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
}
