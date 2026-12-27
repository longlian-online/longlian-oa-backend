package online.longlian.app.service.user;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.OrganizationMapper;
import online.longlian.app.mapper.OrganizationMemberMapper;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.bo.user.OrgSimpleInfoBO;
import online.longlian.app.pojo.bo.user.UserConfigParamsBO;
import online.longlian.app.pojo.bo.user.UserConfigResultBO;
import online.longlian.app.pojo.bo.user.UserEmailNotificationRecipientResultBO;
import online.longlian.app.pojo.bo.user.UserGetMyInfoResultBO;
import online.longlian.app.pojo.bo.user.UserSwitchOrgParamsBO;
import online.longlian.app.pojo.bo.user.UserSwitchOrgResultBO;
import online.longlian.app.pojo.bo.user.UserUpdateMyInfoParamsBO;
import online.longlian.app.pojo.bo.common.ResourceBindParamsBO;
import online.longlian.app.pojo.entity.Organization;
import online.longlian.app.pojo.entity.OrganizationMember;
import online.longlian.app.pojo.entity.User;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.app.service.rbac.OrgRbacService;
import online.longlian.app.infra.storage.ImageResizePreset;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.common.enumeration.Status;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 用户个人资料、偏好配置、展示名与组织切换处理。
 */
@Component
@RequiredArgsConstructor
public class UserProfileHandler {

    private static final TypeReference<Map<String, Object>> CONFIG_MAP_TYPE = new TypeReference<>() {
    };

    private final OrganizationMapper organizationMapper;
    private final OrganizationMemberMapper organizationMemberMapper;
    private final ResourceService resourceService;
    private final OrgRbacService orgRbacService;
    private final UserMapper userMapper;
    private final OrganizationMembershipService organizationMembershipService;
    private final ObjectMapper objectMapper;

    UserGetMyInfoResultBO getMyInfo(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new AppException(ResultCode.USER_NOT_EXIT);
        }
        UserGetMyInfoResultBO.UserGetMyInfoResultBOBuilder builder = UserGetMyInfoResultBO.builder()
                .id(user.getId())
                .username(user.getUsername())
                .email(user.getEmail())
                .nickname(user.getNickname())
                .defaultOrgId(user.getDefaultOrgId());
        if (user.getAvatarFileId() != null && user.getAvatarFileId() > 0) {
            builder.avatarUrl(ImageResizePreset.AVATAR.apply(resourceService.getResourceReadUrl(user.getAvatarFileId())));
        }
        return builder.build();
    }

    UserConfigResultBO getConfig(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new AppException(ResultCode.USER_NOT_EXIT);
        }
        return new UserConfigResultBO(parseConfigMap(user.getConfig()));
    }

    void replaceConfig(UserConfigParamsBO params) {
        if (userMapper.replaceConfig(params.getUserId(), writeConfigJson(params.getConfig())) == 0) {
            throw new AppException(ResultCode.USER_NOT_EXIT);
        }
    }

    void patchConfig(UserConfigParamsBO params) {
        if (userMapper.patchConfig(params.getUserId(), writeConfigJson(params.getConfig())) == 0) {
            throw new AppException(ResultCode.USER_NOT_EXIT);
        }
    }

    UserEmailNotificationRecipientResultBO getEmailNotificationRecipient(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            return null;
        }
        return toEmailRecipient(user);
    }

    Map<Long, UserEmailNotificationRecipientResultBO> getEmailNotificationRecipients(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = userIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        List<User> users = userMapper.selectBatchIds(ids);
        if (users == null || users.isEmpty()) {
            return Map.of();
        }
        Map<Long, UserEmailNotificationRecipientResultBO> result = new LinkedHashMap<>(users.size());
        for (User user : users) {
            if (user != null && user.getId() != null) {
                result.put(user.getId(), toEmailRecipient(user));
            }
        }
        return Map.copyOf(result);
    }

    private UserEmailNotificationRecipientResultBO toEmailRecipient(User user) {
        EmailNotificationPreference.Parsed preference = EmailNotificationPreference.parse(user.getConfig(), objectMapper);
        return new UserEmailNotificationRecipientResultBO(
                user.getEmail(),
                preference.emailNotificationsEnabled(),
                preference.disabledKinds(),
                preference.organizationPreferences());
    }

    private Map<String, Object> parseConfigMap(String config) {
        if (config == null || config.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            Map<String, Object> parsed = objectMapper.readValue(config, CONFIG_MAP_TYPE);
            return parsed != null ? parsed : new LinkedHashMap<>();
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("用户配置解析失败", exception);
        }
    }

    private String writeConfigJson(Map<String, Object> config) {
        try {
            return objectMapper.writeValueAsString(config);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("用户配置序列化失败", exception);
        }
    }

    Map<Long, String> displayNames(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = userIds.stream().filter(id -> id != null).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, User> users = userMapper.selectList(new LambdaQueryWrapper<User>().in(User::getId, ids))
                .stream()
                .collect(Collectors.toMap(User::getId, user -> user));
        Map<Long, String> names = new LinkedHashMap<>();
        for (Long id : ids) {
            names.put(id, displayName(users.get(id), id));
        }
        return names;
    }

    private String displayName(User user, Long userId) {
        if (user != null && StringUtils.hasText(user.getNickname())) {
            return user.getNickname();
        }
        if (user != null && StringUtils.hasText(user.getUsername())) {
            return user.getUsername();
        }
        return String.valueOf(userId);
    }

    List<OrgSimpleInfoBO> getMyOrganizations(Long userId) {
        List<OrganizationMember> members = organizationMemberMapper.selectList(
                new LambdaQueryWrapper<OrganizationMember>()
                        .eq(OrganizationMember::getUserId, userId)
                        .eq(OrganizationMember::getStatus, Status.ENABLED));
        if (members.isEmpty()) {
            return List.of();
        }

        List<Long> orgIds = members.stream().map(OrganizationMember::getOrgId).distinct().toList();
        List<Organization> orgs = organizationMapper.selectBatchIds(orgIds).stream()
                .filter(org -> org.getStatus() == Status.ENABLED)
                .toList();

        List<Long> avatarFileIds = orgs.stream()
                .map(Organization::getAvatarFileId)
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        Map<Long, String> avatarUrlMap = avatarFileIds.isEmpty()
                ? Collections.emptyMap()
                : ImageResizePreset.AVATAR.apply(resourceService.getResourceReadUrls(avatarFileIds));
        Map<Long, OrganizationMember> memberByOrg = members.stream()
                .filter(member -> member.getOrgId() != null)
                .collect(Collectors.toMap(
                        OrganizationMember::getOrgId,
                        member -> member,
                        (left, right) -> left));

        return orgs.stream()
                .map(org -> {
                    OrganizationMember member = memberByOrg.get(org.getId());
                    return OrgSimpleInfoBO.builder()
                            .id(org.getId())
                            .name(org.getName())
                            .avatarUrl(avatarUrlMap.get(org.getAvatarFileId()))
                            .role(member != null ? member.getOrgRole() : null)
                            .permissions(orgRbacService.resolveEffectivePermissions(org.getId(), member))
                            .siteNavigationEnabled(Boolean.TRUE.equals(org.getSiteNavigationEnabled()))
                            .build();
                })
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    void updateMyInfo(UserUpdateMyInfoParamsBO params) {
        LambdaUpdateWrapper<User> updateWrapper = new LambdaUpdateWrapper<User>()
                .eq(User::getId, params.getUserId())
                .set(User::getNickname, params.getNickname());
        // 只改昵称时不传头像，不能把现有头像写成空。编号没变时不重复绑定。
        Long currentAvatarFileId = null;
        if (params.getAvatarFileId() != null) {
            User user = userMapper.selectById(params.getUserId());
            currentAvatarFileId = user.getAvatarFileId();
            updateWrapper.set(User::getAvatarFileId, params.getAvatarFileId());
        }
        userMapper.update(null, updateWrapper);
        if (params.getAvatarFileId() != null && params.getAvatarFileId() > 0
                && !params.getAvatarFileId().equals(currentAvatarFileId)) {
            resourceService.bindBizResource(ResourceBindParamsBO.builder()
                    .resourceId(params.getAvatarFileId())
                    .bizType("avatar")
                    .bizId(params.getUserId())
                    .creatorId(params.getUserId())
                    .build());
        }
    }

    UserSwitchOrgResultBO switchOrg(UserSwitchOrgParamsBO params) {
        OrganizationMember member = organizationMembershipService.requireEnabledMember(
                params.getUserId(), params.getOrgId());
        userMapper.update(null, new LambdaUpdateWrapper<User>()
                .eq(User::getId, params.getUserId())
                .set(User::getDefaultOrgId, params.getOrgId()));

        Organization organization = organizationMapper.selectById(params.getOrgId());
        String avatarUrl = null;
        if (organization.getAvatarFileId() != null && organization.getAvatarFileId() > 0) {
            avatarUrl = ImageResizePreset.AVATAR.apply(resourceService.getResourceReadUrl(organization.getAvatarFileId()));
        }

        return UserSwitchOrgResultBO.builder()
                .id(organization.getId())
                .name(organization.getName())
                .avatarUrl(avatarUrl)
                .role(StringUtils.hasText(member.getOrgRole()) ? member.getOrgRole() : null)
                .siteNavigationEnabled(Boolean.TRUE.equals(organization.getSiteNavigationEnabled()))
                .build();
    }
}
