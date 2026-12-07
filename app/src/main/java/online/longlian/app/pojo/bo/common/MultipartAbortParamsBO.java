package online.longlian.app.pojo.bo.common;

public record MultipartAbortParamsBO(
        Long userId,
        Long orgId,
        Long fileId,
        String uploadId
) {
}
