package online.longlian.app.pojo.bo.common;

/**
 * 用户展示摘要（含已按 AVATAR 规格缩放的头像读取链接）。
 */
public record UserSummaryBO(
        Long id,
        String username,
        String nickname,
        String email,
        Long avatarFileId,
        String avatarUrl
) {
}
