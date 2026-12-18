package online.longlian.app.infra.storage;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.constants.CommonConstants;
import online.longlian.app.common.properties.StorageProperties;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.ResourceMapper;
import online.longlian.app.pojo.bo.common.PresignedUploadUrlParamsBO;
import online.longlian.app.pojo.bo.common.LocalFileReadParamsBO;
import online.longlian.app.pojo.bo.common.PresignedUploadUrlResultBO;
import online.longlian.app.pojo.bo.common.ResourceBindParamsBO;
import online.longlian.app.pojo.bo.common.ResourceBindBatchParamsBO;
import online.longlian.app.pojo.bo.common.ResourceCreateParamsBO;
import online.longlian.app.pojo.bo.common.ResourceUsageSummaryBO;
import online.longlian.app.pojo.bo.common.ResourceProbeParamsBO;
import online.longlian.app.pojo.bo.common.ResourceReadUrlGetResultBO;
import online.longlian.app.pojo.bo.common.ActivatedResourceResultBO;
import online.longlian.app.pojo.bo.common.ActivatedResourceReadResultBO;
import online.longlian.app.pojo.entity.Resource;
import online.longlian.app.pojo.bo.common.ResourceCreateResultBO;
import online.longlian.app.common.util.ContentDispositionUtil;
import online.longlian.common.enumeration.FileProcessStatus;
import online.longlian.common.enumeration.StorageType;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import static com.baomidou.mybatisplus.core.toolkit.Wrappers.lambdaQuery;

@Service
@RequiredArgsConstructor
public class ResourceService {

    private final ResourceMapper resourceMapper;
    private final StorageServiceFactory storageFactory;
    private final CdnUrlSigner cdnUrlSigner;
    private final LocalFileUrlSigner localFileUrlSigner;

    private final StorageProperties storageProperties;
    private final Clock clock;
    private final ResourceReadMetadataCache resourceReadMetadataCache;

    public ResourceCreateResultBO create(ResourceCreateParamsBO params) {
        Resource file = buildPendingResource(params);

        // 4. 获取上传链接；附件类业务把原文件名写进对象头，下载时由存储/CDN 透传还原名称。
        StorageService storageService = storageFactory.get(file.getStorageType());
        String contentDisposition = contentDispositionFor(params);
        PresignedUploadUrlResultBO uploadBO = storageService.generatePresignedUploadUrl(
                new PresignedUploadUrlParamsBO(
                        file.getStorageKey(), contentDisposition, file.getFileMime(), file.getFileSize()));

        resourceMapper.insert(file);

        return new ResourceCreateResultBO(file.getId(), uploadBO.getUploadUrl(), uploadBO.getKey(),
                file.getStorageType(), uploadBO.getContentDisposition());
    }

    Resource buildPendingResource(ResourceCreateParamsBO params) {
        rejectOversized(params);
        if (isImageBusiness(params.getBizType()) && !params.getFileMime().startsWith("image/")) {
            throw new AppException(ResultCode.PARAM_ERROR, "头像、封面、缩略图和站点图标只能上传图片");
        }
        long fileId = IdWorker.getId();
        String storageKey = buildStorageKey(params.getBizType(), fileId, params.getFileExt());
        LocalDateTime now = LocalDateTime.now(clock);
        return Resource.builder()
                .id(fileId)
                .orgId(params.getOrgId())
                .storageType(storageProperties.getType())
                .storageKey(storageKey)
                .fileName(params.getFileName())
                .fileExt(params.getFileExt())
                .fileSize(params.getFileSize())
                .fileMime(params.getFileMime())
                .bizType(params.getBizType())
                .bizId(0L)
                .processStatus(FileProcessStatus.Pending)
                .creatorId(params.getCreatorId())
                .createdAt(now)
                .updatedAt(now)
                .build();
    }

    String contentDispositionFor(ResourceCreateParamsBO params) {
        return isAttachmentBusiness(params.getBizType())
                ? ContentDispositionUtil.attachment(params.getFileName())
                : null;
    }

    public String getResourceReadUrl(Long fileId) {
        Map<Long, ResourceReadUrlGetResultBO> resourceMap = this.getResourceReadUrls(List.of(fileId));
        ResourceReadUrlGetResultBO resource = resourceMap.get(fileId);
        if (resource == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT);
        }
        return resource.getUrl();
    }

    /**
     * 为指定已激活资源签发自定义有效期（如 7 天）的读取链接，用于 Webhook 等长期外部投递场景。
     */
    public Optional<online.longlian.app.pojo.bo.common.ResourceReadUrlExpiryBO> signReadUrlWithTtl(
            Long fileId, long ttlSeconds) {
        if (fileId == null || ttlSeconds <= 0) {
            return Optional.empty();
        }
        Resource resource = resourceMapper.selectOne(lambdaQuery(Resource.class)
                .select(Resource::getId, Resource::getStorageKey, Resource::getStorageType)
                .eq(Resource::getId, fileId)
                .eq(Resource::getProcessStatus, FileProcessStatus.Activated));
        if (resource == null) {
            return Optional.empty();
        }
        StorageService storageService = storageFactory.get(resource.getStorageType());
        String readUrl = storageService.getResourceReadUrl(resource.getStorageKey(), ttlSeconds);
        LocalDateTime expireAt = LocalDateTime.now(clock).plusSeconds(ttlSeconds);
        return Optional.of(new online.longlian.app.pojo.bo.common.ResourceReadUrlExpiryBO(readUrl, expireAt));
    }

    /**
     * 获取资源读取链接
     * <p><strong>调用方须自行检查是否有权限读取该资源</strong></p>
     * @return key: 资源ID, value: 资源读取链接 BO 对象
     *
     */
    public Map<Long, ResourceReadUrlGetResultBO> getResourceReadUrls(List<Long> resourceIds) {
        if (resourceIds == null || resourceIds.isEmpty()) {
            return new HashMap<>();
        }
        List<Long> distinctIds = resourceIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (distinctIds.isEmpty()) {
            return new HashMap<>();
        }

        Map<Long, Resource> cachedById = resourceReadMetadataCache.getAll(distinctIds);
        List<Long> missingIds = new ArrayList<>();
        for (Long id : distinctIds) {
            if (!cachedById.containsKey(id)) {
                missingIds.add(id);
            }
        }

        List<Resource> resources = new ArrayList<>(cachedById.values());
        if (!missingIds.isEmpty()) {
            LambdaQueryWrapper<Resource> query = lambdaQuery(Resource.class).select(
                    Resource::getId,
                    Resource::getStorageKey,
                    Resource::getStorageType,
                    Resource::getOrgId,
                    Resource::getBizType,
                    Resource::getFileName
            ).in(Resource::getId, missingIds);
            query.eq(Resource::getProcessStatus, FileProcessStatus.Activated);

            List<Resource> loaded = resourceMapper.selectList(query);
            if (!loaded.isEmpty()) {
                resourceReadMetadataCache.putAll(loaded);
                resources.addAll(loaded);
            }
        }

        long cdnTimestamp = isCdnEnabled() && !resources.isEmpty() ? currentCdnTimestamp() : 0;

        Map<Long, ResourceReadUrlGetResultBO> result = new HashMap<>(resources.size());
        for (Resource resource : resources) {
            result.put(resource.getId(), new ResourceReadUrlGetResultBO(
                    getCdnReadUrl(resource, cdnTimestamp),
                    resource.getOrgId(),
                    resource.getStorageKey()
            ));
        }
        return result;
    }

    private String getCdnReadUrl(Resource resource, long cdnTimestamp) {
        if (!isCdnEnabled()) {
            // CDN 关闭时读取走存储原生 URL；附件类业务带原文件名覆盖响应头，下载名即原文件名。
            StorageService storageService = storageFactory.get(resource.getStorageType());
            if (!isAttachmentBusiness(resource.getBizType())) {
                return storageService.getResourceReadUrl(resource.getStorageKey());
            }
            return storageService.getResourceReadUrl(resource.getStorageKey(),
                    ContentDispositionUtil.attachment(resource.getFileName()));
        }
        if (resource.getStorageType() != StorageType.LOCAL) {
            return cdnUrlSigner.sign(resource.getStorageKey(), cdnTimestamp);
        }
        LocalFileReadParamsBO signed = localFileUrlSigner.sign(resource.getStorageKey(),
                Math.addExact(cdnTimestamp, storageProperties.getCdn().getAuthTtlSeconds()));
        String query = "key=" + UriUtils.encodeQueryParam(signed.key(), StandardCharsets.UTF_8)
                + "&expires=" + signed.expires()
                + "&signature=" + signed.signature();
        return cdnUrlSigner.signPath("/common/file/local", query, cdnTimestamp);
    }

    private long currentCdnTimestamp() {
        StorageProperties.CdnConfig cdn = storageProperties.getCdn();
        long authTtlSeconds = cdn.getAuthTtlSeconds();
        int urlReusePercent = cdn.getUrlReusePercent();
        long reuseWindowSeconds = authTtlSeconds / 100 * urlReusePercent
                + ((authTtlSeconds % 100) * urlReusePercent) / 100;
        if (authTtlSeconds <= 1 || urlReusePercent <= 0 || urlReusePercent >= 100
                || reuseWindowSeconds <= 0 || reuseWindowSeconds >= authTtlSeconds) {
            throw new IllegalStateException("CDN 鉴权有效期和链接复用比例配置无效");
        }
        return Math.multiplyExact(Math.floorDiv(clock.instant().getEpochSecond(), reuseWindowSeconds), reuseWindowSeconds);
    }

    private boolean isCdnEnabled() {
        return storageProperties.getCdn() != null && storageProperties.getCdn().isEnabled();
    }

    /** 查询某个业务对象下已激活的资源。不匹配的 ID 不返回，也不签名。 */
    public Map<Long, ActivatedResourceResultBO> findActivated(String bizType, Long bizId, Long orgId, List<Long> resourceIds) {
        if (resourceIds == null || resourceIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Resource> resources = loadResources(resourceIds);
        Map<Long, ActivatedResourceResultBO> matched = new HashMap<>();
        for (Long resourceId : resourceIds) {
            Resource resource = resources.get(resourceId);
            if (resource == null || !Objects.equals(resource.getOrgId(), orgId)
                    || !Objects.equals(resource.getBizType(), bizType)
                    || !Objects.equals(resource.getBizId(), bizId)
                    || resource.getProcessStatus() != FileProcessStatus.Activated) {
                continue;
            }
            matched.put(resourceId, new ActivatedResourceResultBO(
                    resource.getId(), resource.getFileName(), resource.getFileSize(), resource.getFileMime(),
                    resource.getStorageType(), resource.getStorageKey(), resource.getOrgId()));
        }
        return matched;
    }

    /** 查询某个业务对象下由指定上传者已激活的资源 ID，供暂存或打回重交跳过重复绑定。 */
    public Set<Long> findActivatedIdsForCreator(String bizType, Long bizId, Long orgId,
                                                Long creatorId, List<Long> resourceIds) {
        if (bizId == null || creatorId == null || resourceIds == null || resourceIds.isEmpty()) {
            return Set.of();
        }
        List<Long> validIds = resourceIds.stream().filter(this::isResourceId).distinct().toList();
        if (validIds.isEmpty()) {
            return Set.of();
        }
        Map<Long, Resource> resources = loadResources(validIds);
        Set<Long> matched = new HashSet<>();
        for (Long resourceId : validIds) {
            Resource resource = resources.get(resourceId);
            if (resource != null
                    && Objects.equals(resource.getCreatorId(), creatorId)
                    && (orgId == null || Objects.equals(resource.getOrgId(), orgId))
                    && Objects.equals(resource.getBizType(), bizType)
                    && Objects.equals(resource.getBizId(), bizId)
                    && resource.getProcessStatus() == FileProcessStatus.Activated) {
                matched.add(resourceId);
            }
        }
        return matched;
    }

    /** 为调用方已经授权的已激活资源签名；存在资源时必须启用 CDN。 */
    public Map<Long, ActivatedResourceReadResultBO> signActivated(Collection<ActivatedResourceResultBO> resources) {
        if (resources.isEmpty()) {
            return Map.of();
        }
        if (!isCdnEnabled()) {
            throw new IllegalStateException("签名读取必须启用 CDN");
        }
        long timestamp = currentCdnTimestamp();
        long expiresAt = Math.addExact(timestamp, storageProperties.getCdn().getAuthTtlSeconds());
        Map<Long, ActivatedResourceReadResultBO> reads = new HashMap<>();
        for (ActivatedResourceResultBO item : resources) {
            Resource resource = Resource.builder()
                    .storageType(item.storageType())
                    .storageKey(item.storageKey())
                    .build();
            reads.put(item.id(), new ActivatedResourceReadResultBO(
                    item.id(), item.fileName(), item.fileSize(), item.fileMime(),
                    getCdnReadUrl(resource, timestamp), expiresAt));
        }
        return reads;
    }

    /**
     * 为调用方已经授权的单个已激活资源按原文件名签发下载链接，每次调用重新签发。
     * <p>CDN 关闭时回退存储原生链接（对象存储携带原文件名响应头，本地由读取接口回写），
     * 有效期按预签名 TTL 估算。
     */
    public ActivatedResourceReadResultBO signDownload(ActivatedResourceResultBO resource) {
        if (isCdnEnabled()) {
            long timestamp = currentCdnTimestamp();
            long expiresAt = Math.addExact(timestamp, storageProperties.getCdn().getAuthTtlSeconds());
            Resource forUrl = Resource.builder()
                    .storageType(resource.storageType())
                    .storageKey(resource.storageKey())
                    .build();
            return new ActivatedResourceReadResultBO(resource.id(), resource.fileName(), resource.fileSize(),
                    resource.fileMime(), getCdnReadUrl(forUrl, timestamp), expiresAt);
        }
        long expiresAt = Math.addExact(clock.instant().getEpochSecond(),
                storageProperties.getPresignedUrlTtlSeconds());
        String readUrl = storageFactory.get(resource.storageType())
                .getResourceReadUrl(resource.storageKey(), ContentDispositionUtil.attachment(resource.fileName()));
        return new ActivatedResourceReadResultBO(resource.id(), resource.fileName(), resource.fileSize(),
                resource.fileMime(), readUrl, expiresAt);
    }

    /** 需要原文件名下载的业务类型：上传时写入对象头，读取时还原。 */
    public static boolean isAttachmentBusiness(String bizType) {
        return "task_submit".equals(bizType) || "project_attachment".equals(bizType);
    }

    /**
     * 把未绑定的上传绑定到业务对象并激活。
     * <p>
     * 不处理旧资源。业务不再引用的已激活资源由弃置任务标记。
     * 已经绑定过的资源不能再次绑定。表单原样保存同一个编号时，由调用方跳过本次绑定。
     * {@code resourceId} 为 {@code null} 或非正数时不绑定。
     */
    public void bindBizResource(ResourceBindParamsBO params) {
        if (params.getBizId() == null || !isResourceId(params.getResourceId())) {
            return;
        }
        bindResources(List.of(params.getResourceId()), scope(params));
    }

    /**
     * 将多份上传绑定到同一业务对象。
     * 仅绑定并激活未绑定的新上传，不废弃其他资源。
     */
    public void bindBizResources(ResourceBindBatchParamsBO params) {
        if (params.getBizId() == null || params.getResourceIds() == null || params.getResourceIds().isEmpty()) {
            return;
        }
        List<Long> resourceIds = new ArrayList<>();
        for (Long resourceId : params.getResourceIds()) {
            if (isResourceId(resourceId)) {
                resourceIds.add(resourceId);
            }
        }
        if (!resourceIds.isEmpty()) {
            bindResources(resourceIds, new BindScope(
                    params.getBizType(), params.getBizId(), params.getCreatorId(), params.getOrgId()));
        }
    }

    private BindScope scope(ResourceBindParamsBO params) {
        return new BindScope(params.getBizType(), params.getBizId(), params.getCreatorId(), params.getOrgId());
    }

    private void bindResources(List<Long> resourceIds, BindScope scope) {
        if (scope.bizType() == null) {
            throw unauthorized();
        }
        Map<Long, Resource> resources = loadResources(resourceIds);
        for (Long resourceId : resourceIds) {
            validateBind(resources.get(resourceId), scope);
        }
        for (Long resourceId : resourceIds) {
            activateBound(resources.get(resourceId), scope);
        }
    }

    private void validateBind(Resource resource, BindScope scope) {
        if (resource == null || !Objects.equals(resource.getCreatorId(), scope.creatorId())
                || (scope.orgId() != null && !Objects.equals(resource.getOrgId(), scope.orgId()))
                || !Objects.equals(resource.getBizType(), scope.bizType())
                || !Objects.equals(resource.getBizId(), 0L)
                || (resource.getProcessStatus() != FileProcessStatus.Pending
                    && resource.getProcessStatus() != FileProcessStatus.Uploaded)) {
            throw unauthorized();
        }
    }

    private void activateBound(Resource resource, BindScope scope) {
        if (resource.getProcessStatus() == FileProcessStatus.Pending) {
            storageFactory.get(resource.getStorageType()).probe(new ResourceProbeParamsBO(
                    resource.getStorageKey(), resource.getFileSize(), resource.getFileMime()));
            int uploaded = resourceMapper.update(null, unboundUpdate(resource.getId(), scope)
                    .eq(Resource::getProcessStatus, FileProcessStatus.Pending)
                    .set(Resource::getProcessStatus, FileProcessStatus.Uploaded)
                    .set(Resource::getUpdatedAt, LocalDateTime.now(clock)));
            if (uploaded != 1) {
                throw unauthorized();
            }
        }
        int activated = resourceMapper.update(null, unboundUpdate(resource.getId(), scope)
                .eq(Resource::getProcessStatus, FileProcessStatus.Uploaded)
                .set(Resource::getBizId, scope.bizId())
                .set(Resource::getProcessStatus, FileProcessStatus.Activated)
                .set(Resource::getUpdatedAt, LocalDateTime.now(clock)));
        if (activated != 1) {
            throw unauthorized();
        }
    }

    private LambdaUpdateWrapper<Resource> unboundUpdate(Long resourceId, BindScope scope) {
        return new LambdaUpdateWrapper<Resource>()
                .eq(Resource::getId, resourceId)
                .eq(scope.orgId() != null, Resource::getOrgId, scope.orgId())
                .eq(Resource::getCreatorId, scope.creatorId())
                .eq(Resource::getBizType, scope.bizType())
                .eq(Resource::getBizId, 0L);
    }

    private record BindScope(String bizType, Long bizId, Long creatorId, Long orgId) {
    }

    /**
     * 汇总仍在库中的封面、缩略图和任务附件。头像不计入。
     */
    public List<ResourceUsageSummaryBO> summarizeUsage(List<Long> orgIds) {
        if (orgIds == null || orgIds.isEmpty()) {
            return List.of();
        }
        return resourceMapper.summarizeUsage(orgIds);
    }

    private Map<Long, Resource> loadResources(List<Long> resourceIds) {
        return resourceMapper.selectList(lambdaQuery(Resource.class).in(Resource::getId, resourceIds))
                .stream().collect(Collectors.toMap(Resource::getId, resource -> resource));
    }

    private boolean isResourceId(Long resourceId) {
        return resourceId != null && resourceId > 0;
    }

    private AppException unauthorized() {
        return new AppException(ResultCode.UNAUTHORIZED_OPERATION, "无权使用该文件");
    }

    public Resource loadPending(String storageKey) {
        Resource resource = resourceMapper.selectOne(new LambdaQueryWrapper<Resource>()
                .eq(Resource::getStorageKey, storageKey)
                .eq(Resource::getProcessStatus, FileProcessStatus.Pending)
                .last("LIMIT 1"));
        if (resource == null) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "无权上传或文件已完成上传");
        }
        return resource;
    }

    public Resource loadActivated(String storageKey) {
        Resource resource = resourceMapper.selectOne(new LambdaQueryWrapper<Resource>()
                .eq(Resource::getStorageKey, storageKey)
                .eq(Resource::getProcessStatus, FileProcessStatus.Activated)
                .last("LIMIT 1"));
        if (resource == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT);
        }
        return resource;
    }

    private String buildStorageKey(String bizType, Long fileId, String ext) {
        return String.format("%s.%s", Paths.get(bizType, String.valueOf(fileId)), ext);
    }

    private void rejectOversized(ResourceCreateParamsBO params) {
        Long fileSize = params.getFileSize();
        if (fileSize == null) {
            return;
        }
        if (("cover".equals(params.getBizType()) || "thumbnail".equals(params.getBizType()))
                && fileSize > CommonConstants.FILE_PROJECT_IMAGE_MAX_SIZE) {
            throw new AppException(ResultCode.PARAM_ERROR, "封面和缩略图不能超过10MB");
        }
        if ("site_icon".equals(params.getBizType())
                && fileSize > CommonConstants.FILE_SITE_ICON_MAX_SIZE) {
            throw new AppException(ResultCode.PARAM_ERROR, "站点图标不能超过2MB");
        }
        if (isArchive(params.getFileExt())) {
            if (fileSize > CommonConstants.FILE_ARCHIVE_MAX_SIZE) {
                throw new AppException(ResultCode.PARAM_ERROR, "压缩包不能超过500MB");
            }
            return;
        }
        if (fileSize > CommonConstants.FILE_UPLOAD_MAX_SIZE) {
            throw new AppException(ResultCode.PARAM_ERROR, "文件大小不能超过50MB");
        }
    }

    private static boolean isArchive(String fileExt) {
        if (fileExt == null) {
            return false;
        }
        return switch (fileExt.toLowerCase(Locale.ROOT)) {
            case "zip", "rar", "7z" -> true;
            default -> false;
        };
    }

    private boolean isImageBusiness(String bizType) {
        return "avatar".equals(bizType)
                || "cover".equals(bizType)
                || "thumbnail".equals(bizType)
                || "site_icon".equals(bizType);
    }

}
