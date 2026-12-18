package online.longlian.app.infra.storage;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * COS 分块上传编排服务。
 * <p>
 * 仅在当前存储后端支持分块上传（COS）时创建分块会话；非 COS 后端（如 LOCAL）自动回退单次预签名直传。
 * 会话元数据保存在 Redis，零数据库表结构变更，合并完成后将 Resource 推进至 {@link FileProcessStatus#Uploaded}，
 * 后续业务提交继续复用 {@link ResourceService#bindBizResource}。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MultipartUploadService {

    public static final String MODE_MULTIPART = "MULTIPART";
    public static final String MODE_SINGLE = "SINGLE";

    private static final int COS_MAX_PARTS = 10_000;

    private final ResourceService resourceService;
    private final ResourceMapper resourceMapper;
    private final StorageServiceFactory storageFactory;
    private final StorageProperties storageProperties;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public MultipartUploadInitResultBO init(ResourceCreateParamsBO params) {
        Resource file = resourceService.buildPendingResource(params);
        StorageService storageService = storageFactory.get(file.getStorageType());
        String contentDisposition = resourceService.contentDispositionFor(params);

        if (!storageService.supportsMultipart()) {
            PresignedUploadUrlResultBO uploadBO = storageService.generatePresignedUploadUrl(
                    new PresignedUploadUrlParamsBO(
                            file.getStorageKey(), contentDisposition, file.getFileMime(), file.getFileSize()));
            resourceMapper.insert(file);
            return new MultipartUploadInitResultBO(
                    MODE_SINGLE,
                    file.getId(),
                    uploadBO.getKey(),
                    file.getStorageType(),
                    null,
                    null,
                    null,
                    uploadBO.getUploadUrl(),
                    uploadBO.getContentDisposition());
        }

        StorageProperties.MultipartConfig multipart = storageProperties.getMultipart();
        long partSize = multipart.getPartSizeBytes();
        int partCount = calculatePartCount(file.getFileSize(), partSize);
        String uploadId = storageService.initiateMultipartUpload(
                file.getStorageKey(), contentDisposition, file.getFileMime());

        MultipartUploadSession session = new MultipartUploadSession(
                file.getId(),
                file.getOrgId(),
                file.getCreatorId(),
                file.getStorageKey(),
                uploadId,
                partSize,
                partCount);
        try {
            resourceMapper.insert(file);
            writeSession(session);
        } catch (RuntimeException exception) {
            cleanupFailedInit(storageService, file.getStorageKey(), uploadId);
            throw exception;
        }

        return new MultipartUploadInitResultBO(
                MODE_MULTIPART,
                file.getId(),
                file.getStorageKey(),
                file.getStorageType(),
                uploadId,
                partSize,
                partCount,
                null,
                null);
    }

    public List<MultipartPartUrlResultBO> signPartUrls(MultipartPartUrlsParamsBO params) {
        StorageProperties.MultipartConfig multipart = storageProperties.getMultipart();
        TreeSet<Integer> distinctParts = new TreeSet<>(params.partNumbers());
        if (distinctParts.isEmpty() || distinctParts.size() > multipart.getMaxBatchParts()) {
            throw new AppException(ResultCode.PARAM_ERROR,
                    "单次最多签发 " + multipart.getMaxBatchParts() + " 个分块上传地址");
        }

        VerifiedContext context = loadVerifiedPendingContext(
                params.fileId(), params.uploadId(), params.userId(), params.orgId());
        int partCount = context.session().partCount();
        for (Integer partNumber : distinctParts) {
            if (partNumber < 1 || partNumber > partCount) {
                throw new AppException(ResultCode.PARAM_ERROR, "分块编号超出范围");
            }
        }

        StorageService storageService = storageFactory.get(context.resource().getStorageType());
        long partUrlTtlSeconds = multipart.getPartUrlTtl().getSeconds();
        return distinctParts.stream()
                .map(partNumber -> new MultipartPartUrlResultBO(
                        partNumber,
                        storageService.generatePresignedPartUploadUrl(
                                context.resource().getStorageKey(),
                                params.uploadId(),
                                partNumber,
                                partUrlTtlSeconds)))
                .toList();
    }

    public void complete(MultipartCompleteParamsBO params) {
        VerifiedContext context = loadVerifiedPendingContext(
                params.fileId(), params.uploadId(), params.userId(), params.orgId());
        List<MultipartCompletedPartBO> sortedParts = validateAndSortParts(
                params.parts(), context.session().partCount());

        Resource resource = context.resource();
        StorageService storageService = storageFactory.get(resource.getStorageType());
        storageService.completeMultipartUpload(resource.getStorageKey(), params.uploadId(), sortedParts);
        storageService.probe(new ResourceProbeParamsBO(
                resource.getStorageKey(), resource.getFileSize(), resource.getFileMime()));

        int updated = resourceMapper.markUploadedIfPending(
                resource.getId(), params.orgId(), params.userId(), LocalDateTime.now(clock));
        if (updated != 1) {
            throw unauthorized();
        }
        deleteSession(resource.getId());
    }

    public void abort(MultipartAbortParamsBO params) {
        Resource resource = resourceMapper.selectById(params.fileId());
        if (resource == null
                || !Objects.equals(resource.getCreatorId(), params.userId())
                || (params.orgId() != null && !Objects.equals(resource.getOrgId(), params.orgId()))) {
            throw unauthorized();
        }
        if (resource.getProcessStatus() == FileProcessStatus.Deprecated) {
            deleteSession(resource.getId());
            return;
        }
        if (resource.getProcessStatus() != FileProcessStatus.Pending
                || !Objects.equals(resource.getBizId(), 0L)) {
            throw new AppException(ResultCode.OPERATION_FAIL, "当前文件状态不可取消上传");
        }

        MultipartUploadSession session = readSession(resource.getId());
        if (session != null && !Objects.equals(session.uploadId(), params.uploadId())) {
            throw unauthorized();
        }

        StorageService storageService = storageFactory.get(resource.getStorageType());
        if (storageService.supportsMultipart()) {
            storageService.abortMultipartUpload(resource.getStorageKey(), params.uploadId());
        }
        resourceMapper.markAbortedIfPending(
                resource.getId(), params.orgId(), params.userId(), LocalDateTime.now(clock));
        deleteSession(resource.getId());
    }

    private VerifiedContext loadVerifiedPendingContext(Long fileId, String uploadId, Long userId, Long orgId) {
        MultipartUploadSession session = readSession(fileId);
        if (session == null) {
            throw new AppException(ResultCode.OPERATION_FAIL, "上传会话已过期，请重新上传");
        }
        if (!Objects.equals(session.uploadId(), uploadId)
                || !Objects.equals(session.creatorId(), userId)
                || (orgId != null && !Objects.equals(session.orgId(), orgId))) {
            throw unauthorized();
        }
        Resource resource = resourceMapper.selectById(fileId);
        if (resource == null
                || !Objects.equals(resource.getCreatorId(), userId)
                || (orgId != null && !Objects.equals(resource.getOrgId(), orgId))
                || !Objects.equals(resource.getBizId(), 0L)
                || resource.getProcessStatus() != FileProcessStatus.Pending) {
            throw unauthorized();
        }
        return new VerifiedContext(session, resource);
    }

    private List<MultipartCompletedPartBO> validateAndSortParts(
            List<MultipartCompletedPartBO> parts, int expectedPartCount) {
        if (parts.size() != expectedPartCount) {
            throw new AppException(ResultCode.PARAM_ERROR, "分块数量不完整");
        }
        Set<Integer> seen = new HashSet<>(expectedPartCount);
        for (MultipartCompletedPartBO part : parts) {
            if (part.partNumber() < 1 || part.partNumber() > expectedPartCount || !seen.add(part.partNumber())) {
                throw new AppException(ResultCode.PARAM_ERROR, "分块编号不合法或存在重复");
            }
        }
        return parts.stream()
                .sorted(Comparator.comparingInt(MultipartCompletedPartBO::partNumber))
                .toList();
    }

    private int calculatePartCount(Long fileSize, long partSize) {
        if (partSize <= 0) {
            throw new IllegalStateException("分块大小配置必须大于0");
        }
        long size = fileSize == null ? 0L : fileSize;
        long count = Math.max(1L, Math.ceilDiv(size, partSize));
        if (count > COS_MAX_PARTS) {
            throw new AppException(ResultCode.PARAM_ERROR, "文件分块数超过对象存储上限");
        }
        return (int) count;
    }

    private void writeSession(MultipartUploadSession session) {
        try {
            redis.opsForValue().set(
                    sessionKey(session.fileId()),
                    objectMapper.writeValueAsString(session),
                    storageProperties.getMultipart().getSessionTtl());
        } catch (Exception exception) {
            throw new IllegalStateException("分块上传会话写入失败", exception);
        }
    }

    private MultipartUploadSession readSession(Long fileId) {
        String json = redis.opsForValue().get(sessionKey(fileId));
        if (json == null) {
            return null;
        }
        try {
            return objectMapper.readValue(json, MultipartUploadSession.class);
        } catch (Exception exception) {
            log.warn("分块上传会话反序列化失败, fileId={}", fileId);
            return null;
        }
    }

    private void deleteSession(Long fileId) {
        redis.delete(sessionKey(fileId));
    }

    private String sessionKey(Long fileId) {
        return RedisConstants.MULTIPART_UPLOAD_SESSION + fileId;
    }

    private void cleanupFailedInit(StorageService storageService, String storageKey, String uploadId) {
        try {
            storageService.abortMultipartUpload(storageKey, uploadId);
        } catch (RuntimeException cleanupException) {
            log.warn("初始化失败后中止远端分块任务异常, storageKey={}, uploadId={}", storageKey, uploadId, cleanupException);
        }
    }

    private AppException unauthorized() {
        return new AppException(ResultCode.UNAUTHORIZED_OPERATION, "无权操作该上传任务");
    }

    private record VerifiedContext(MultipartUploadSession session, Resource resource) {
    }

    record MultipartUploadSession(
            Long fileId,
            Long orgId,
            Long creatorId,
            String storageKey,
            String uploadId,
            long partSize,
            int partCount
    ) {
    }
}
