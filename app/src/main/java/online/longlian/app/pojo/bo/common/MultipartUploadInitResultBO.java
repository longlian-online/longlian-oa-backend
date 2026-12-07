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
}
