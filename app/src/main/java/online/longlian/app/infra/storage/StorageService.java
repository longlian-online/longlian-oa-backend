package online.longlian.app.infra.storage;

import online.longlian.app.pojo.bo.common.MultipartCompletedPartBO;
import online.longlian.app.pojo.bo.common.PresignedUploadUrlParamsBO;
import online.longlian.app.pojo.bo.common.PresignedUploadUrlResultBO;
import online.longlian.app.pojo.bo.common.ResourceProbeParamsBO;
import online.longlian.common.enumeration.StorageType;

import java.util.List;
import java.util.Map;
import java.util.OptionalLong;

/**
 * 文件存储策略接口。
 * <p>
 * 定义文件上传和读取的统一抽象，支持多种存储后端。
 * 各实现通过 {@link StorageServiceFactory} 按配置的存储类型自动路由。
 * <p>
 * 文件上传采用预签名 URL 模式：服务端生成带时效的上传 URL，客户端直传文件到存储后端。
 */
public interface StorageService {

    /**
     * 自标识存储类型，供 {@link StorageServiceFactory} 自动注册和路由。
     *
     * @return 当前策略对应的存储类型枚举
     */
    StorageType getStorageType();

    /**
     * 生成预签名上传 URL。
     *
     * @param params 包含文件名、业务类型等上传参数
     * @return 包含预签名 URL 和文件访问 key 的上传凭证
     */
    PresignedUploadUrlResultBO generatePresignedUploadUrl(PresignedUploadUrlParamsBO params);

    /**
     * 获取单个文件的读取 URL。
     *
     * @param key 文件存储 key
     * @return 按存储策略生成的可访问 URL；私有存储返回短时授权链接
     */
    String getResourceReadUrl(String key);

    /**
     * 获取指定有效期的单个文件读取 URL。
     */
    default String getResourceReadUrl(String key, long ttlSeconds) {
        return getResourceReadUrl(key);
    }

    /**
     * 批量获取文件的访问 URL。
     *
     * @param keys 文件 key 列表
     * @return key 到 URL 的映射
     */
    Map<String, String> getResourceReadUrls(List<String> keys);

    /**
     * 获取单个文件的读取 URL，并让响应携带原文件名的 Content-Disposition。
     * <p>
     * 仅对象存储支持响应头覆盖；不支持或不关心文件名的实现可忽略 fileName。
     *
     * @param key 文件存储 key
     * @param fileName 原始文件名；null 表示沿用{@link #getResourceReadUrl(String)}行为
     * @return 按存储策略生成的可访问 URL；私有存储返回短时授权链接
     */
    String getResourceReadUrl(String key, String fileName);

    /**
     * 确认文件已由存储后端完整保存。
     */
    void probe(ResourceProbeParamsBO params);

    /**
     * 删除精确存储 key 对应的实际文件或对象。
     *
     * @param key 文件存储 key
     */
    void delete(String key);

    /**
     * 读取对象的实际字节数。对象不存在时返回 empty，不把缺失当成零字节。
     */
    OptionalLong findContentLength(String key);

    /**
     * 当前存储后端是否支持分块上传。仅 COS 返回 true。
     */
    default boolean supportsMultipart() {
        return false;
    }

    /**
     * 初始化分块上传任务并返回远端 uploadId。
     */
    default String initiateMultipartUpload(String key, String contentDisposition) {
        throw new UnsupportedOperationException("当前存储后端不支持分块上传");
    }

    /**
     * 初始化分块上传任务并返回远端 uploadId，同时写入对象 Content-Type 元数据。
     */
    default String initiateMultipartUpload(String key, String contentDisposition, String contentType) {
        return initiateMultipartUpload(key, contentDisposition);
    }

    /**
     * 为指定分块生成带时效的 PUT 预签名上传地址。
     */
    default String generatePresignedPartUploadUrl(String key, String uploadId, int partNumber, long ttlSeconds) {
        throw new UnsupportedOperationException("当前存储后端不支持分块上传");
    }

    /**
     * 合并所有已上传分块为最终对象。
     */
    default void completeMultipartUpload(String key, String uploadId, List<MultipartCompletedPartBO> parts) {
        throw new UnsupportedOperationException("当前存储后端不支持分块上传");
    }

    /**
     * 中止分块上传并释放未合并分片。
     */
    default void abortMultipartUpload(String key, String uploadId) {
        throw new UnsupportedOperationException("当前存储后端不支持分块上传");
    }

}
