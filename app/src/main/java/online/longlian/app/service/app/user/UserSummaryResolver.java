package online.longlian.app.service.app.user;

import lombok.RequiredArgsConstructor;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.bo.common.UserSummaryBO;
import online.longlian.app.pojo.entity.User;
import online.longlian.app.service.resource.ImageResizePreset;
import online.longlian.app.service.resource.ResourceService;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 批量解析用户展示摘要与 64x64 头像读取链接，消除各 Assembler/Service 中的重复拼装。
 */
@Component
@RequiredArgsConstructor
public class UserSummaryResolver {

    private final UserMapper userMapper;
    private final ResourceService resourceService;

    public Map<Long, UserSummaryBO> resolveByIds(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Long> distinctIds = userIds.stream()
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        if (distinctIds.isEmpty()) {
            return Collections.emptyMap();
        }

        List<User> users = userMapper.selectBatchIds(distinctIds);
        if (users == null || users.isEmpty()) {
            return Collections.emptyMap();
        }

        List<Long> avatarFileIds = users.stream()
                .map(User::getAvatarFileId)
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        Map<Long, String> avatarUrlMap = avatarFileIds.isEmpty()
                ? Collections.emptyMap()
                : ImageResizePreset.AVATAR.apply(resourceService.getResourceReadUrls(avatarFileIds));

        return users.stream()
                .map(user -> new UserSummaryBO(
                        user.getId(),
                        user.getUsername(),
                        user.getNickname(),
                        user.getEmail(),
                        user.getAvatarFileId(),
                        user.getAvatarFileId() != null ? avatarUrlMap.get(user.getAvatarFileId()) : null))
                .collect(Collectors.toMap(UserSummaryBO::id, Function.identity()));
    }

    public UserSummaryBO resolveOne(Long userId) {
        if (userId == null || userId <= 0) {
            return null;
        }
        return resolveByIds(List.of(userId)).get(userId);
    }

    public String resolveAvatarUrl(Long avatarFileId) {
        if (Objects.isNull(avatarFileId) || avatarFileId <= 0) {
            return null;
        }
        return ImageResizePreset.AVATAR.apply(resourceService.getResourceReadUrl(avatarFileId));
    }
}
