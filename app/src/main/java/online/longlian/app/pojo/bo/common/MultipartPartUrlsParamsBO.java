package online.longlian.app.pojo.bo.common;

import java.util.List;

public record MultipartPartUrlsParamsBO(
        Long userId,
        Long orgId,
        Long fileId,
        String uploadId,
        List<Integer> partNumbers
) {
}
