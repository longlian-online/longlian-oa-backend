package online.longlian.app.infra.storage;

import com.qcloud.cos.COSClient;
import com.qcloud.cos.ClientConfig;
import com.qcloud.cos.auth.BasicCOSCredentials;
import com.qcloud.cos.auth.COSCredentials;
import com.qcloud.cos.exception.CosServiceException;
import com.qcloud.cos.http.HttpMethodName;
import com.qcloud.cos.model.AbortMultipartUploadRequest;
import com.qcloud.cos.model.CompleteMultipartUploadRequest;
import com.qcloud.cos.model.GeneratePresignedUrlRequest;
import com.qcloud.cos.model.InitiateMultipartUploadRequest;
import com.qcloud.cos.model.ObjectMetadata;
import com.qcloud.cos.model.PartETag;
import com.qcloud.cos.model.ResponseHeaderOverrides;
import com.qcloud.cos.region.Region;
import lombok.extern.slf4j.Slf4j;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.properties.StorageProperties;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.pojo.bo.common.MultipartCompletedPartBO;
import online.longlian.app.pojo.bo.common.PresignedUploadUrlParamsBO;
import online.longlian.app.pojo.bo.common.PresignedUploadUrlResultBO;
import online.longlian.app.pojo.bo.common.ResourceProbeParamsBO;
import online.longlian.common.enumeration.StorageType;
import org.springframework.beans.factory.DisposableBean;

import java.net.URL;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.stream.Collectors;

/**
 * 腾讯云 COS 对象存储实现，由 {@link CloudStorageConfiguration} 按配置按需注册。
 */
@Slf4j
class CosStorageService implements StorageService, DisposableBean {

    private final String bucket;
    private final long presignedUrlTtlMillis;
    private final COSClient cosClient;

    CosStorageService(StorageProperties.CosConfig config, long presignedUrlTtlSeconds) {
        this(config.getBucket(), presignedUrlTtlSeconds, createClient(config));
    }

    CosStorageService(String bucket, long presignedUrlTtlSeconds, COSClient cosClient) {
        this.bucket = bucket;
        this.presignedUrlTtlMillis = Math.multiplyExact(presignedUrlTtlSeconds, 1000L);
        this.cosClient = cosClient;
    }

    private static COSClient createClient(StorageProperties.CosConfig config) {
        COSCredentials cred = new BasicCOSCredentials(config.getSecretId(), config.getSecretKey());
        ClientConfig clientConfig = new ClientConfig(new Region(config.getRegion()));
        return new COSClient(cred, clientConfig);
    }

    @Override
    public StorageType getStorageType() {
        return StorageType.COS;
    }

    private String getPresignUrl(String key, HttpMethodName method, String contentDisposition) {
        Date expiration = new Date(System.currentTimeMillis() + presignedUrlTtlMillis);
        GeneratePresignedUrlRequest request = new GeneratePresignedUrlRequest(bucket, key, method);
        request.setExpiration(expiration);
        if (contentDisposition != null) {
            // content-disposition 属于 COS 默认必签头：签名后前端上传必须逐字携带该头，
            // COS 把它存为对象元数据，读取时经 CDN/预签名透传，浏览器下载名即原文件名。
            request.putCustomRequestHeader("Content-Disposition", contentDisposition);
        }
        URL url = cosClient.generatePresignedUrl(request);
        return url.toString();
    }

    @Override
    public PresignedUploadUrlResultBO generatePresignedUploadUrl(PresignedUploadUrlParamsBO params) {
        return new PresignedUploadUrlResultBO(
                getPresignUrl(params.getKey(), HttpMethodName.PUT, params.getContentDisposition()),
                params.getKey(), params.getContentDisposition());
    }

    @Override
    public String getResourceReadUrl(String key) {
        return getPresignUrl(key, HttpMethodName.GET, null);
    }

    @Override
    public String getResourceReadUrl(String key, long ttlSeconds) {
        Date expiration = new Date(System.currentTimeMillis() + Math.multiplyExact(ttlSeconds, 1000L));
        GeneratePresignedUrlRequest request = new GeneratePresignedUrlRequest(bucket, key, HttpMethodName.GET);
        request.setExpiration(expiration);
        return cosClient.generatePresignedUrl(request).toString();
    }

    /** 读取时通过 response-content-disposition 覆盖响应头，让直连预签名下载也还原原文件名。 */
    @Override
    public String getResourceReadUrl(String key, String fileName) {
        if (fileName == null) {
            return getPresignUrl(key, HttpMethodName.GET, null);
        }
        Date expiration = new Date(System.currentTimeMillis() + presignedUrlTtlMillis);
        GeneratePresignedUrlRequest request = new GeneratePresignedUrlRequest(bucket, key, HttpMethodName.GET);
        request.setExpiration(expiration);
        request.setResponseHeaders(new ResponseHeaderOverrides().withContentDisposition(fileName));
        return cosClient.generatePresignedUrl(request).toString();
    }

    @Override
    public Map<String, String> getResourceReadUrls(List<String> keys) {
        return keys.stream().collect(Collectors.toMap(key -> key, this::getResourceReadUrl));
    }

    @Override
    public void probe(ResourceProbeParamsBO params) {
        try {
            if (cosClient.getObjectMetadata(bucket, params.storageKey()).getContentLength()
                    != params.expectedSize()) {
                throw incompleteFile();
            }
        } catch (AppException e) {
            throw e;
        } catch (RuntimeException e) {
            throw incompleteFile();
        }
    }

    @Override
    public void delete(String key) {
        cosClient.deleteObject(bucket, key);
    }

    @Override
    public OptionalLong findContentLength(String key) {
        try {
            return OptionalLong.of(cosClient.getObjectMetadata(bucket, key).getContentLength());
        } catch (CosServiceException exception) {
            if (exception.getStatusCode() == 404) {
                return OptionalLong.empty();
            }
            throw exception;
        }
    }

    @Override
    public boolean supportsMultipart() {
        return true;
    }

    @Override
    public String initiateMultipartUpload(String key, String contentDisposition) {
        InitiateMultipartUploadRequest request = new InitiateMultipartUploadRequest(bucket, key);
        if (contentDisposition != null) {
            ObjectMetadata metadata = new ObjectMetadata();
            metadata.setContentDisposition(contentDisposition);
            request.setObjectMetadata(metadata);
        }
        return cosClient.initiateMultipartUpload(request).getUploadId();
    }

    @Override
    public String generatePresignedPartUploadUrl(String key, String uploadId, int partNumber, long ttlSeconds) {
        Date expiration = new Date(System.currentTimeMillis() + Math.multiplyExact(ttlSeconds, 1000L));
        GeneratePresignedUrlRequest request = new GeneratePresignedUrlRequest(bucket, key, HttpMethodName.PUT);
        request.setExpiration(expiration);
        request.addRequestParameter("partNumber", String.valueOf(partNumber));
        request.addRequestParameter("uploadId", uploadId);
        return cosClient.generatePresignedUrl(request).toString();
    }

    @Override
    public void completeMultipartUpload(String key, String uploadId, List<MultipartCompletedPartBO> parts) {
        // COS SDK RequestXmlFactory.convertToXmlByteArray 会对 partETags 原地执行 Collections.sort，必须传入可变列表。
        List<PartETag> partETags = parts.stream()
                .sorted(Comparator.comparingInt(MultipartCompletedPartBO::partNumber))
                .map(part -> new PartETag(part.partNumber(), part.eTag()))
                .collect(Collectors.toCollection(ArrayList::new));
        CompleteMultipartUploadRequest request =
                new CompleteMultipartUploadRequest(bucket, key, uploadId, partETags);
        cosClient.completeMultipartUpload(request);
    }

    @Override
    public void abortMultipartUpload(String key, String uploadId) {
        try {
            cosClient.abortMultipartUpload(new AbortMultipartUploadRequest(bucket, key, uploadId));
        } catch (CosServiceException exception) {
            // 会话已过期或已中止时 COS 返回 404 NoSuchUpload，按幂等成功处理。
            if (exception.getStatusCode() == 404) {
                return;
            }
            throw exception;
        }
    }

    private AppException incompleteFile() {
        return new AppException(ResultCode.OPERATION_FAIL, "文件未完成上传或内容不匹配");
    }

    @Override
    public void destroy() {
        this.cosClient.shutdown();
        log.info("COS 客户端已关闭");
    }
}
