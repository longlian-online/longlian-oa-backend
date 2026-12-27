package online.longlian.app.pojo.bo.project;

import java.time.LocalDateTime;

public record ProjectMaintainerItemBO(
        Long userId,
        String nickname,
        String avatarUrl,
        LocalDateTime createdAt
) {
}
