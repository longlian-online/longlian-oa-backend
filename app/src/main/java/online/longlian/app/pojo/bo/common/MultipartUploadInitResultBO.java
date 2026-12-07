package online.longlian.app.pojo.bo.common;

import online.longlian.common.enumeration.StorageType;

public record MultipartUploadInitResultBO(
        String mode,
        Long fileId,
        String key,
        StorageType storageType,
        String uploadId,
        Long partSize,
        Integer partCount,
        String uploadUrl,
        String contentDisposition
) {
    public static final String MODE_MULTIPART = "MULTIPART";
    public static final String MODE_SINGLE = "SINGLE";

    public static MultipartUploadInitResultBO multipart(Long fileId,
                                                        String key,
                                                        StorageType storageType,
                                                        String uploadId,
                                                        long partSize,
                                                        int partCount) {
        return new MultipartUploadInitResultBO(
                MODE_MULTIPART, fileId, key, storageType, uploadId, partSize, partCount, null, null);
    }

    public static MultipartUploadInitResultBO single(Long fileId,
                                                     String key,
                                                     StorageType storageType,
                                                     String uploadUrl,
                                                     String contentDisposition) {
        return new MultipartUploadInitResultBO(
                MODE_SINGLE, fileId, key, storageType, null, null, null, uploadUrl, contentDisposition);
    }
}
