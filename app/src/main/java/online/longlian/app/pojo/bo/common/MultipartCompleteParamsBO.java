package online.longlian.app.pojo.bo.common;

import java.util.List;

public record MultipartCompleteParamsBO(
        Long userId,
        Long orgId,
        Long fileId,
        String uploadId,
        List<MultipartCompletedPartBO> parts
) {
}
