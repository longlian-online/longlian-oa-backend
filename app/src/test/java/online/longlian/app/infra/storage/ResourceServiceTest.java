package online.longlian.app.infra.storage;

import online.longlian.app.common.properties.StorageProperties;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.pojo.bo.common.PresignedUploadUrlResultBO;
import online.longlian.app.mapper.ResourceMapper;
import online.longlian.app.pojo.bo.common.PresignedUploadUrlParamsBO;
import online.longlian.app.pojo.bo.common.ResourceCreateParamsBO;
import online.longlian.app.pojo.entity.Resource;
import online.longlian.app.pojo.bo.common.ResourceCreateResultBO;
import org.mockito.ArgumentCaptor;
import online.longlian.common.enumeration.StorageType;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ExtendWith(MockitoExtension.class)
public class ResourceServiceTest {
    @Mock
    private  ResourceMapper resourceMapper;

    @Mock
    private StorageServiceFactory storageServiceFactory;

    @Mock
    private StorageService storageService;

    @Mock
    private ResourceReadMetadataCache resourceReadMetadataCache;

    @InjectMocks
    private ResourceService resourceService;

    @BeforeEach
    void setUp() {
        StorageProperties storageProperties = new StorageProperties();
        storageProperties.setType(StorageType.COS);
        storageProperties.setCos(new StorageProperties.CosConfig());
        resourceService = new ResourceService(resourceMapper, storageServiceFactory,
                new CdnUrlSigner("https://cdn.example", "test-secret", Clock.systemUTC()),
                new LocalFileUrlSigner("test-local-signing-secret-32-bytes", storageProperties, Clock.systemUTC()),
                storageProperties, Clock.systemUTC(), resourceReadMetadataCache);
    }

    @Test
    void testCreate() {
        ResourceCreateParamsBO params = new ResourceCreateParamsBO(1L, 1L, "test_file", "txt", 100L, "", "biz");
        PresignedUploadUrlResultBO presignedUploadUrlResult = PresignedUploadUrlResultBO.builder()
                .uploadUrl("xxxxxx").key("xxxxxx").contentDisposition("attachment; filename=\"file.txt\"").build();
        Mockito.when(resourceMapper.insert(Mockito.any(Resource.class))).thenReturn(1);
        Mockito.when(storageServiceFactory.get(Mockito.any())).thenReturn(storageService);
        Mockito.when(storageService.generatePresignedUploadUrl(Mockito.any())).thenReturn(presignedUploadUrlResult);

        Assertions.assertDoesNotThrow(() -> resourceService.create(params));
    }

    /** 只有任务提交附件携带 disposition；头像封面保持原行为。 */
    @Test
    void testCreateTaskSubmitCarriesDisposition() {
        ResourceCreateParamsBO params = new ResourceCreateParamsBO(1L, 1L, "我的文件.docx", "docx", 100L,
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "task_submit");
        Mockito.when(resourceMapper.insert(Mockito.any(Resource.class))).thenReturn(1);
        Mockito.when(storageServiceFactory.get(Mockito.any())).thenReturn(storageService);
        Mockito.when(storageService.generatePresignedUploadUrl(Mockito.any()))
                .thenAnswer(invocation -> {
                    PresignedUploadUrlParamsBO uploadParams = invocation.getArgument(0);
                    return PresignedUploadUrlResultBO.builder()
                            .uploadUrl("xxxxxx").key(uploadParams.getKey())
                            .contentDisposition(uploadParams.getContentDisposition())
                            .build();
                });

        ResourceCreateResultBO vo = resourceService.create(params);

        ArgumentCaptor<PresignedUploadUrlParamsBO> uploadParams =
                ArgumentCaptor.forClass(PresignedUploadUrlParamsBO.class);
        Mockito.verify(storageService).generatePresignedUploadUrl(uploadParams.capture());
        assertThat(uploadParams.getValue().getContentDisposition())
                .startsWith("attachment; filename=\"____.docx\"; filename*=UTF-8''%E6%88%91")
                .endsWith(".docx");
        assertThat(vo.getContentDisposition()).isEqualTo(uploadParams.getValue().getContentDisposition());
    }

    /** 非任务附件业务不生成 disposition。 */
    @Test
    void testCreateAvatarOmitsDisposition() {
        ResourceCreateParamsBO params = new ResourceCreateParamsBO(1L, 1L, "avatar.png", "png", 100L,
                "image/png", "avatar");
        Mockito.when(resourceMapper.insert(Mockito.any(Resource.class))).thenReturn(1);
        Mockito.when(storageServiceFactory.get(Mockito.any())).thenReturn(storageService);
        Mockito.when(storageService.generatePresignedUploadUrl(Mockito.any()))
                .thenAnswer(invocation -> {
                    PresignedUploadUrlParamsBO uploadParams = invocation.getArgument(0);
                    return PresignedUploadUrlResultBO.builder()
                            .uploadUrl("xxxxxx").key(uploadParams.getKey())
                            .contentDisposition(uploadParams.getContentDisposition())
                            .build();
                });

        ResourceCreateResultBO vo = resourceService.create(params);

        assertThat(vo.getContentDisposition()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"cover", "thumbnail"})
    void create_projectImageLargerThanTenMegabytes_rejectedBeforeInsert(String bizType) {
        assertThatThrownBy(() -> resourceService.create(new ResourceCreateParamsBO(
                1L, 1L, "image.webp", "webp", 10L * 1024 * 1024 + 1, "image/webp", bizType)))
                .isInstanceOfSatisfying(AppException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo(ResultCode.PARAM_ERROR.getCode());
                });
        Mockito.verify(resourceMapper, Mockito.never()).insert(Mockito.any(Resource.class));
    }

    @ParameterizedTest
    @CsvSource({
            "clip.mp4, mp4, video/mp4, task_submit",
            "clip.webm, webm, video/webm, project_attachment",
            "voice.mp3, mp3, audio/mpeg, task_submit",
            "voice.m4a, m4a, audio/mp4, project_attachment"
    })
    void create_mediaAtFiftyMegabytes_createsResource(String fileName, String fileExt, String fileMime, String bizType) {
        allowCreate();

        resourceService.create(new ResourceCreateParamsBO(
                1L, 1L, fileName, fileExt, 50L * 1024 * 1024, fileMime, bizType));

        Mockito.verify(resourceMapper).insert(Mockito.any(Resource.class));
    }

    @Test
    void create_avatarVideo_rejected() {
        assertThatThrownBy(() -> resourceService.create(new ResourceCreateParamsBO(
                1L, 1L, "avatar.mp4", "mp4", 100L, "video/mp4", "avatar")))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("只能上传图片");
        Mockito.verify(resourceMapper, Mockito.never()).insert(Mockito.any(Resource.class));
    }

    @Test
    void create_thumbnailNonImage_rejected() {
        assertThatThrownBy(() -> resourceService.create(new ResourceCreateParamsBO(
                1L, 1L, "thumb.pdf", "pdf", 100L, "application/pdf", "thumbnail")))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("只能上传图片");
        Mockito.verify(resourceMapper, Mockito.never()).insert(Mockito.any(Resource.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"zip", "rar", "7z", "ZIP"})
    void create_archiveAtFiveHundredMegabytes_createsResource(String fileExt) {
        allowCreate();

        resourceService.create(new ResourceCreateParamsBO(
                1L, 1L, "pack." + fileExt, fileExt, 500L * 1024 * 1024, "application/zip", "task_submit"));

        Mockito.verify(resourceMapper).insert(Mockito.any(Resource.class));
    }

    @Test
    void create_archiveAboveOrdinaryLimit_createsResource() {
        allowCreate();

        resourceService.create(new ResourceCreateParamsBO(
                1L, 1L, "pack.zip", "zip", 50L * 1024 * 1024 + 1, "application/zip", "task_submit"));

        Mockito.verify(resourceMapper).insert(Mockito.any(Resource.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"zip", "rar", "7z"})
    void create_archiveAboveFiveHundredMegabytes_rejectedBeforeInsert(String fileExt) {
        assertThatThrownBy(() -> resourceService.create(new ResourceCreateParamsBO(
                1L, 1L, "pack." + fileExt, fileExt, 500L * 1024 * 1024 + 1, "application/zip", "task_submit")))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("压缩包不能超过500MB");
        Mockito.verify(resourceMapper, Mockito.never()).insert(Mockito.any(Resource.class));
    }

    @Test
    void create_plainFileAtFiftyMegabytes_createsResource() {
        allowCreate();

        resourceService.create(new ResourceCreateParamsBO(
                1L, 1L, "notes.pdf", "pdf", 50L * 1024 * 1024, "application/pdf", "task_submit"));

        Mockito.verify(resourceMapper).insert(Mockito.any(Resource.class));
    }

    @Test
    void create_plainFileAboveFiftyMegabytes_rejectedBeforeInsert() {
        assertThatThrownBy(() -> resourceService.create(new ResourceCreateParamsBO(
                1L, 1L, "notes.pdf", "pdf", 50L * 1024 * 1024 + 1, "application/pdf", "task_submit")))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("文件大小不能超过50MB");
        Mockito.verify(resourceMapper, Mockito.never()).insert(Mockito.any(Resource.class));
    }

    @Test
    void create_coverArchiveAboveTenMegabytes_rejectedBeforeInsert() {
        assertThatThrownBy(() -> resourceService.create(new ResourceCreateParamsBO(
                1L, 1L, "cover.zip", "zip", 10L * 1024 * 1024 + 1, "application/zip", "cover")))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("封面和缩略图不能超过10MB");
        Mockito.verify(resourceMapper, Mockito.never()).insert(Mockito.any(Resource.class));
    }

    @Test
    void create_siteIconAboveTwoMegabytesOrNonImage_rejectedBeforeInsert() {
        assertThatThrownBy(() -> resourceService.create(new ResourceCreateParamsBO(
                1L, 1L, "icon.png", "png", 2L * 1024 * 1024 + 1, "image/png", "site_icon")))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("站点图标不能超过2MB");

        assertThatThrownBy(() -> resourceService.create(new ResourceCreateParamsBO(
                1L, 1L, "icon.pdf", "pdf", 1024L, "application/pdf", "site_icon")))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("只能上传图片");
        Mockito.verify(resourceMapper, Mockito.never()).insert(Mockito.any(Resource.class));
    }

    @Test
    void create_fileSizeUnknown_skipsSizeCheck() {
        allowCreate();

        resourceService.create(new ResourceCreateParamsBO(
                1L, 1L, "notes.txt", "txt", null, "text/plain", "task_submit"));

        Mockito.verify(resourceMapper).insert(Mockito.any(Resource.class));
    }

    @Test
    void create_fileExtMissing_skipsArchiveCheck() {
        allowCreate();

        resourceService.create(new ResourceCreateParamsBO(
                1L, 1L, "notes", null, 100L, "text/plain", "task_submit"));

        Mockito.verify(resourceMapper).insert(Mockito.any(Resource.class));
    }

    @Test
    void summarizeUsage_emptyOrgIds_returnsEmptyWithoutQuery() {
        assertThat(resourceService.summarizeUsage(List.of())).isEmpty();
        assertThat(resourceService.summarizeUsage(null)).isEmpty();

        Mockito.verify(resourceMapper, Mockito.never()).summarizeUsage(Mockito.anyList());
    }

    @Test
    void shouldSignActivatedOnlyWhenCdnEnabled() {
        online.longlian.app.common.properties.StorageProperties props = new online.longlian.app.common.properties.StorageProperties();
        CdnUrlSigner cdnSigner = Mockito.mock(CdnUrlSigner.class);
        LocalFileUrlSigner localSigner = Mockito.mock(LocalFileUrlSigner.class);
        ResourceService service = new ResourceService(
                resourceMapper, storageServiceFactory, cdnSigner, localSigner, props,
                java.time.Clock.fixed(java.time.Instant.parse("2026-11-29T10:00:00Z"), java.time.ZoneOffset.UTC),
                resourceReadMetadataCache);

        online.longlian.app.pojo.bo.common.ActivatedResourceResultBO item = new online.longlian.app.pojo.bo.common.ActivatedResourceResultBO(
                10L, "doc.pdf", 512L, "application/pdf", online.longlian.common.enumeration.StorageType.COS, "task_submit/10.pdf", 1L);

        assertThatThrownBy(() -> service.signActivated(List.of(item)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CDN");

        StorageProperties.CdnConfig cdnCfg = new StorageProperties.CdnConfig();
        cdnCfg.setEnabled(true);
        cdnCfg.setUrlPrefix("https://cdn.example.com");
        cdnCfg.setAuthKey("secret");
        cdnCfg.setAuthTtlSeconds(300L);
        props.setCdn(cdnCfg);
        Mockito.when(cdnSigner.sign(Mockito.eq("task_submit/10.pdf"), Mockito.any(Long.class)))
                .thenReturn("https://cdn.example.com/task_submit/10.pdf?sign=1");

        var result = service.signActivated(List.of(item));
        assertThat(result).containsKey(10L);
        assertThat(result.get(10L).readUrl()).isEqualTo("https://cdn.example.com/task_submit/10.pdf?sign=1");
    }

    @Test
    void findActivatedIdsForCreator_returnsOnlyOwnedActivatedMatchingResources() {
        assertThat(resourceService.findActivatedIdsForCreator("task_submit", null, 1L, 10L, List.of(1L))).isEmpty();
        assertThat(resourceService.findActivatedIdsForCreator("task_submit", 5L, 1L, null, List.of(1L))).isEmpty();
        assertThat(resourceService.findActivatedIdsForCreator("task_submit", 5L, 1L, 10L, List.of())).isEmpty();
        assertThat(resourceService.findActivatedIdsForCreator("task_submit", 5L, 1L, 10L, java.util.Arrays.asList(0L, -1L, null))).isEmpty();

        Resource owned = Resource.builder().id(101L).orgId(1L).creatorId(10L)
                .bizType("task_submit").bizId(5L).processStatus(online.longlian.common.enumeration.FileProcessStatus.Activated).build();
        Resource otherCreator = Resource.builder().id(102L).orgId(1L).creatorId(99L)
                .bizType("task_submit").bizId(5L).processStatus(online.longlian.common.enumeration.FileProcessStatus.Activated).build();
        Resource otherBiz = Resource.builder().id(103L).orgId(1L).creatorId(10L)
                .bizType("task_submit").bizId(6L).processStatus(online.longlian.common.enumeration.FileProcessStatus.Activated).build();
        Resource pending = Resource.builder().id(104L).orgId(1L).creatorId(10L)
                .bizType("task_submit").bizId(5L).processStatus(online.longlian.common.enumeration.FileProcessStatus.Pending).build();
        Mockito.when(resourceMapper.selectList(Mockito.any())).thenReturn(List.of(owned, otherCreator, otherBiz, pending));

        assertThat(resourceService.findActivatedIdsForCreator(
                "task_submit", 5L, 1L, 10L, List.of(101L, 102L, 103L, 104L, 105L)))
                .containsExactly(101L);
    }

    private void allowCreate() {
        Mockito.when(resourceMapper.insert(Mockito.any(Resource.class))).thenReturn(1);
        Mockito.when(storageServiceFactory.get(Mockito.any())).thenReturn(storageService);
        Mockito.when(storageService.generatePresignedUploadUrl(Mockito.any()))
                .thenReturn(PresignedUploadUrlResultBO.builder().uploadUrl("xxxxxx").key("k").build());
    }
}
