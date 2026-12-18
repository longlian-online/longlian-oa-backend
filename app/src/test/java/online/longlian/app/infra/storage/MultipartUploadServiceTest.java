package online.longlian.app.infra.storage;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import online.longlian.app.common.constants.RedisConstants;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.properties.StorageProperties;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.ResourceMapper;
import online.longlian.app.pojo.bo.common.MultipartAbortParamsBO;
import online.longlian.app.pojo.bo.common.MultipartCompleteParamsBO;
import online.longlian.app.pojo.bo.common.MultipartCompletedPartBO;
import online.longlian.app.pojo.bo.common.MultipartPartUrlResultBO;
import online.longlian.app.pojo.bo.common.MultipartPartUrlsParamsBO;
import online.longlian.app.pojo.bo.common.MultipartUploadInitResultBO;
import online.longlian.app.pojo.bo.common.PresignedUploadUrlParamsBO;
import online.longlian.app.pojo.bo.common.PresignedUploadUrlResultBO;
import online.longlian.app.pojo.bo.common.ResourceCreateParamsBO;
import online.longlian.app.pojo.bo.common.ResourceProbeParamsBO;
import online.longlian.app.pojo.entity.Resource;
import online.longlian.common.enumeration.FileProcessStatus;
import online.longlian.common.enumeration.StorageType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MultipartUploadServiceTest {

    @Mock
    private ResourceMapper resourceMapper;
    @Mock
    private StorageServiceFactory storageFactory;
    @Mock
    private StorageService storageService;
    @Mock
    private CdnUrlSigner cdnUrlSigner;
    @Mock
    private LocalFileUrlSigner localFileUrlSigner;
    @Mock
    private ResourceReadMetadataCache readMetadataCache;
    @Mock
    private StringRedisTemplate redis;
    @Mock
    private ValueOperations<String, String> valueOps;

    private final ObjectMapper objectMapper = JsonMapper.builder().build();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-07T04:00:00Z"), ZoneOffset.UTC);

    private StorageProperties storageProperties;
    private ResourceService resourceService;
    private MultipartUploadService service;

    @BeforeEach
    void setUp() {
        storageProperties = new StorageProperties();
        storageProperties.setType(StorageType.COS);
        storageProperties.getMultipart().setPartSizeBytes(5L * 1024 * 1024);
        storageProperties.getMultipart().setSessionTtl(Duration.ofHours(2));
        storageProperties.getMultipart().setPartUrlTtl(Duration.ofHours(2));
        storageProperties.getMultipart().setMaxBatchParts(20);

        resourceService = new ResourceService(
                resourceMapper, storageFactory, cdnUrlSigner, localFileUrlSigner,
                storageProperties, clock, readMetadataCache);
        service = new MultipartUploadService(
                resourceService, resourceMapper, storageFactory, storageProperties, redis, objectMapper, clock);

        lenient().when(redis.opsForValue()).thenReturn(valueOps);
        lenient().when(storageFactory.get(any())).thenReturn(storageService);
    }

    @Test
    void shouldFallbackToSingleModeWhenStorageDoesNotSupportMultipart() {
        storageProperties.setType(StorageType.LOCAL);
        when(storageService.supportsMultipart()).thenReturn(false);
        when(storageService.generatePresignedUploadUrl(any(PresignedUploadUrlParamsBO.class)))
                .thenAnswer(inv -> {
                    PresignedUploadUrlParamsBO p = inv.getArgument(0);
                    return new PresignedUploadUrlResultBO("http://local/upload", p.getKey(), p.getContentDisposition());
                });

        ResourceCreateParamsBO params = new ResourceCreateParamsBO(
                10L, 20L, "pack.zip", "zip", 20L * 1024 * 1024, "application/zip", "task_submit");
        MultipartUploadInitResultBO result = service.init(params);

        assertThat(result.mode()).isEqualTo(MultipartUploadService.MODE_SINGLE);
        assertThat(result.storageType()).isEqualTo(StorageType.LOCAL);
        assertThat(result.uploadUrl()).isEqualTo("http://local/upload");
        assertThat(result.uploadId()).isNull();
        verify(resourceMapper).insert(any(Resource.class));
        verify(valueOps, never()).set(anyString(), anyString(), any(Duration.class));
    }

    @Test
    void shouldInitCosMultipartAndStoreRedisSession() {
        when(storageService.supportsMultipart()).thenReturn(true);
        when(storageService.initiateMultipartUpload(anyString(), anyString(), anyString())).thenReturn("cos-up-1");

        ResourceCreateParamsBO params = new ResourceCreateParamsBO(
                10L, 20L, "pack.zip", "zip", 12L * 1024 * 1024, "application/zip", "task_submit");
        MultipartUploadInitResultBO result = service.init(params);

        assertThat(result.mode()).isEqualTo(MultipartUploadService.MODE_MULTIPART);
        assertThat(result.uploadId()).isEqualTo("cos-up-1");
        assertThat(result.partSize()).isEqualTo(5L * 1024 * 1024);
        assertThat(result.partCount()).isEqualTo(3);
        verify(resourceMapper).insert(any(Resource.class));
        verify(valueOps).set(
                eq(RedisConstants.MULTIPART_UPLOAD_SESSION + result.fileId()),
                anyString(),
                eq(Duration.ofHours(2)));
    }

    @Test
    void shouldAbortRemoteUploadWhenInitPersistenceFails() {
        when(storageService.supportsMultipart()).thenReturn(true);
        when(storageService.initiateMultipartUpload(anyString(), any(), any())).thenReturn("cos-up-fail");
        doThrow(new RuntimeException("redis down"))
                .when(valueOps).set(anyString(), anyString(), any(Duration.class));

        ResourceCreateParamsBO params = new ResourceCreateParamsBO(
                10L, 20L, "pack.zip", "zip", 12L * 1024 * 1024, "application/zip", "task_submit");

        assertThatThrownBy(() -> service.init(params))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("分块上传会话写入失败");
        verify(storageService).abortMultipartUpload(anyString(), eq("cos-up-fail"));
    }

    @Test
    void shouldSignPartUrlsWith2HourTtlAndDeduplicate() throws Exception {
        long fileId = 99L;
        MultipartUploadService.MultipartUploadSession session = new MultipartUploadService.MultipartUploadSession(
                fileId, 20L, 10L, "task_submit/99.zip", "up-99", 5L * 1024 * 1024, 4);
        when(valueOps.get(RedisConstants.MULTIPART_UPLOAD_SESSION + fileId))
                .thenReturn(objectMapper.writeValueAsString(session));
        when(resourceMapper.selectById(fileId)).thenReturn(pendingResource(fileId, 10L, 20L, 16L * 1024 * 1024));
        when(storageService.generatePresignedPartUploadUrl("task_submit/99.zip", "up-99", 1, 7200L))
                .thenReturn("https://cos/p1");
        when(storageService.generatePresignedPartUploadUrl("task_submit/99.zip", "up-99", 3, 7200L))
                .thenReturn("https://cos/p3");

        List<MultipartPartUrlResultBO> urls = service.signPartUrls(
                new MultipartPartUrlsParamsBO(10L, 20L, fileId, "up-99", List.of(3, 1, 3)));

        assertThat(urls).containsExactly(
                new MultipartPartUrlResultBO(1, "https://cos/p1"),
                new MultipartPartUrlResultBO(3, "https://cos/p3"));
    }

    @Test
    void shouldRejectSignPartUrlsWhenOutOfRangeOrCrossUser() throws Exception {
        long fileId = 99L;
        MultipartUploadService.MultipartUploadSession session = new MultipartUploadService.MultipartUploadSession(
                fileId, 20L, 10L, "task_submit/99.zip", "up-99", 5L * 1024 * 1024, 2);
        when(valueOps.get(RedisConstants.MULTIPART_UPLOAD_SESSION + fileId))
                .thenReturn(objectMapper.writeValueAsString(session));
        when(resourceMapper.selectById(fileId)).thenReturn(pendingResource(fileId, 10L, 20L, 8L * 1024 * 1024));

        assertThatThrownBy(() -> service.signPartUrls(
                new MultipartPartUrlsParamsBO(10L, 20L, fileId, "up-99", List.of(3))))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("超出范围");

        assertThatThrownBy(() -> service.signPartUrls(
                new MultipartPartUrlsParamsBO(999L, 20L, fileId, "up-99", List.of(1))))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getCode())
                .isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());
    }

    @Test
    void shouldCompleteMultipartProbeAndMarkUploaded() throws Exception {
        long fileId = 100L;
        MultipartUploadService.MultipartUploadSession session = new MultipartUploadService.MultipartUploadSession(
                fileId, 20L, 10L, "task_submit/100.zip", "up-100", 5L * 1024 * 1024, 2);
        when(valueOps.get(RedisConstants.MULTIPART_UPLOAD_SESSION + fileId))
                .thenReturn(objectMapper.writeValueAsString(session));
        when(resourceMapper.selectById(fileId)).thenReturn(pendingResource(fileId, 10L, 20L, 8L * 1024 * 1024));
        when(resourceMapper.markUploadedIfPending(eq(fileId), eq(20L), eq(10L), any(LocalDateTime.class)))
                .thenReturn(1);

        service.complete(new MultipartCompleteParamsBO(
                10L, 20L, fileId, "up-100", List.of(
                        new MultipartCompletedPartBO(2, "\"e2\""),
                        new MultipartCompletedPartBO(1, "\"e1\""))));

        verify(storageService).completeMultipartUpload(
                eq("task_submit/100.zip"),
                eq("up-100"),
                eq(List.of(new MultipartCompletedPartBO(1, "\"e1\""), new MultipartCompletedPartBO(2, "\"e2\""))));
        verify(storageService).probe(new ResourceProbeParamsBO("task_submit/100.zip", 8L * 1024 * 1024, "application/zip"));
        verify(redis).delete(RedisConstants.MULTIPART_UPLOAD_SESSION + fileId);
    }

    @Test
    void shouldRejectIncompleteOrDuplicatePartsOnComplete() throws Exception {
        long fileId = 100L;
        MultipartUploadService.MultipartUploadSession session = new MultipartUploadService.MultipartUploadSession(
                fileId, 20L, 10L, "task_submit/100.zip", "up-100", 5L * 1024 * 1024, 2);
        when(valueOps.get(RedisConstants.MULTIPART_UPLOAD_SESSION + fileId))
                .thenReturn(objectMapper.writeValueAsString(session));
        when(resourceMapper.selectById(fileId)).thenReturn(pendingResource(fileId, 10L, 20L, 8L * 1024 * 1024));

        assertThatThrownBy(() -> service.complete(new MultipartCompleteParamsBO(
                10L, 20L, fileId, "up-100", List.of(new MultipartCompletedPartBO(1, "\"e1\"")))))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("不完整");

        assertThatThrownBy(() -> service.complete(new MultipartCompleteParamsBO(
                10L, 20L, fileId, "up-100", List.of(
                        new MultipartCompletedPartBO(1, "\"e1\""),
                        new MultipartCompletedPartBO(1, "\"e1\"")))))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("重复");
    }

    @Test
    void shouldAbortPendingMultipartAndBeIdempotentForDeprecated() {
        long fileId = 101L;
        Resource pending = pendingResource(fileId, 10L, 20L, 8L * 1024 * 1024);
        when(resourceMapper.selectById(fileId)).thenReturn(pending);
        when(valueOps.get(RedisConstants.MULTIPART_UPLOAD_SESSION + fileId)).thenReturn(null);
        when(storageService.supportsMultipart()).thenReturn(true);

        service.abort(new MultipartAbortParamsBO(10L, 20L, fileId, "up-101"));

        verify(storageService).abortMultipartUpload("task_submit/101.zip", "up-101");
        verify(resourceMapper).markAbortedIfPending(eq(fileId), eq(20L), eq(10L), any(LocalDateTime.class));
        verify(redis).delete(RedisConstants.MULTIPART_UPLOAD_SESSION + fileId);

        Resource deprecated = pendingResource(fileId, 10L, 20L, 8L * 1024 * 1024);
        deprecated.setProcessStatus(FileProcessStatus.Deprecated);
        when(resourceMapper.selectById(fileId)).thenReturn(deprecated);
        service.abort(new MultipartAbortParamsBO(10L, 20L, fileId, "up-101"));
    }

    @Test
    void shouldCoverBatchLimitExpiredCorruptSessionAndAbortGuards() throws Exception {
        // 超过批量签发上限
        storageProperties.getMultipart().setMaxBatchParts(2);
        assertThatThrownBy(() -> service.signPartUrls(
                new MultipartPartUrlsParamsBO(10L, 20L, 1L, "up", List.of(1, 2, 3))))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("单次最多签发");

        // 会话不存在或 JSON 损坏
        when(valueOps.get(RedisConstants.MULTIPART_UPLOAD_SESSION + 2L)).thenReturn("not-json");
        assertThatThrownBy(() -> service.signPartUrls(
                new MultipartPartUrlsParamsBO(10L, 20L, 2L, "up", List.of(1))))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("已过期");

        // 资源状态非 Pending 时无法完成或取消
        long fileId = 102L;
        MultipartUploadService.MultipartUploadSession session = new MultipartUploadService.MultipartUploadSession(
                fileId, 20L, 10L, "task_submit/102.zip", "up-102", 5L * 1024 * 1024, 1);
        when(valueOps.get(RedisConstants.MULTIPART_UPLOAD_SESSION + fileId))
                .thenReturn(objectMapper.writeValueAsString(session));
        Resource uploaded = pendingResource(fileId, 10L, 20L, 5L * 1024 * 1024);
        uploaded.setProcessStatus(FileProcessStatus.Uploaded);
        when(resourceMapper.selectById(fileId)).thenReturn(uploaded);

        assertThatThrownBy(() -> service.complete(new MultipartCompleteParamsBO(
                10L, 20L, fileId, "up-102", List.of(new MultipartCompletedPartBO(1, "\"e1\"")))))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getCode())
                .isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());

        assertThatThrownBy(() -> service.abort(new MultipartAbortParamsBO(10L, 20L, fileId, "up-102")))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("不可取消");

        // Redis 中 uploadId 不匹配时拒绝 abort
        Resource pending = pendingResource(fileId, 10L, 20L, 5L * 1024 * 1024);
        when(resourceMapper.selectById(fileId)).thenReturn(pending);
        assertThatThrownBy(() -> service.abort(new MultipartAbortParamsBO(10L, 20L, fileId, "wrong-up")))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getCode())
                .isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());

        // 并发更新冲突（markUploadedIfPending 返回 0）
        when(resourceMapper.markUploadedIfPending(eq(fileId), eq(20L), eq(10L), any(LocalDateTime.class)))
                .thenReturn(0);
        assertThatThrownBy(() -> service.complete(new MultipartCompleteParamsBO(
                10L, 20L, fileId, "up-102", List.of(new MultipartCompletedPartBO(1, "\"e1\"")))))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getCode())
                .isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());

        // 跨用户 abort 被拒
        assertThatThrownBy(() -> service.abort(new MultipartAbortParamsBO(999L, 20L, fileId, "up-102")))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getCode())
                .isEqualTo(ResultCode.UNAUTHORIZED_OPERATION.getCode());

        // 非法分块大小配置与超出 COS 分块数上限
        storageProperties.getMultipart().setPartSizeBytes(0L);
        when(storageService.supportsMultipart()).thenReturn(true);
        assertThatThrownBy(() -> service.init(new ResourceCreateParamsBO(
                10L, 20L, "pack.zip", "zip", 10L * 1024 * 1024, "application/zip", "task_submit")))
                .isInstanceOf(IllegalStateException.class);

        storageProperties.getMultipart().setPartSizeBytes(100L);
        assertThatThrownBy(() -> service.init(new ResourceCreateParamsBO(
                10L, 20L, "pack.zip", "zip", 2_000_000L, "application/zip", "task_submit")))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("上限");

        // 初始化持久化失败且远端补偿 abort 也抛异常时应吞掉补偿异常并抛出原异常
        storageProperties.getMultipart().setPartSizeBytes(5L * 1024 * 1024);
        when(storageService.initiateMultipartUpload(anyString(), any(), any())).thenReturn("cos-up-err");
        doThrow(new RuntimeException("redis down"))
                .when(valueOps).set(anyString(), anyString(), any(Duration.class));
        doThrow(new RuntimeException("cos abort down"))
                .when(storageService).abortMultipartUpload(anyString(), eq("cos-up-err"));
        assertThatThrownBy(() -> service.init(new ResourceCreateParamsBO(
                10L, 20L, "pack.zip", "zip", 12L * 1024 * 1024, "application/zip", "task_submit")))
                .isInstanceOf(IllegalStateException.class);
    }

    private Resource pendingResource(long id, long creatorId, long orgId, long size) {
        return Resource.builder()
                .id(id)
                .creatorId(creatorId)
                .orgId(orgId)
                .storageType(StorageType.COS)
                .storageKey("task_submit/" + id + ".zip")
                .fileName("pack.zip")
                .fileExt("zip")
                .fileSize(size)
                .fileMime("application/zip")
                .bizType("task_submit")
                .bizId(0L)
                .processStatus(FileProcessStatus.Pending)
                .build();
    }
}
