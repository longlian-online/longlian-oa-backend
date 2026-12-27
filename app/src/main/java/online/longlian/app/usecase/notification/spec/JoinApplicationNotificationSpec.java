package online.longlian.app.usecase.notification.spec;

import online.longlian.app.usecase.notification.CollaborationNotificationRegistry;
import online.longlian.app.usecase.notification.CollaborationNotificationSpec;
import online.longlian.app.usecase.notification.EmailGroupingPolicy;

import lombok.RequiredArgsConstructor;
import online.longlian.app.mapper.GroupApplicationMapper;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.bo.notification.NotificationResolvedSourceBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceResultBO;
import online.longlian.app.pojo.entity.GroupApplication;
import online.longlian.app.pojo.entity.User;
import online.longlian.common.enumeration.InboxNotificationKind;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class JoinApplicationNotificationSpec implements CollaborationNotificationSpec {

    private final GroupApplicationMapper groupApplicationMapper;
    private final UserMapper userMapper;

    @Override
    public InboxNotificationKind kind() {
        return InboxNotificationKind.JOIN_APPLICATION;
    }

    @Override
    public String label() {
        return "入组申请";
    }

    @Override
    public String preferenceHint() {
        return "仅组织管理员会收到。";
    }

    @Override
    public EmailGroupingPolicy emailGroupingPolicy() {
        return EmailGroupingPolicy.SHARED_TO;
    }

    @Override
    public Map<Long, NotificationResolvedSourceBO> resolve(Long orgId, List<Long> sourceIds) {
        Map<Long, GroupApplication> applications = sourceIds.isEmpty() ? Map.of()
                : groupApplicationMapper.selectBatchIds(sourceIds).stream()
                        .collect(Collectors.toMap(GroupApplication::getId, Function.identity()));
        List<Long> applicantIds = applications.values().stream()
                .filter(application -> orgId.equals(application.getOrgId()))
                .map(GroupApplication::getUserId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, User> applicants = applicantIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(applicantIds).stream()
                        .collect(Collectors.toMap(User::getId, Function.identity()));

        Map<Long, NotificationResolvedSourceBO> results = new HashMap<>();
        for (Long id : sourceIds) {
            GroupApplication application = applications.get(id);
            String applicantName = application == null ? "" : applicantName(application);
            if (application == null || !orgId.equals(application.getOrgId()) || !StringUtils.hasText(applicantName)) {
                results.put(id, CollaborationNotificationRegistry.unavailable(label()));
                continue;
            }
            User applicant = application.getUserId() == null ? null : applicants.get(application.getUserId());
            List<Long> images = applicant != null && applicant.getAvatarFileId() != null && applicant.getAvatarFileId() > 0
                    ? List.of(applicant.getAvatarFileId()) : List.of();
            String avatarFallback = applicantName.substring(0, 1);
            results.put(id, new NotificationResolvedSourceBO(
                    NotificationSourceResultBO.builder().applicantName(applicantName).build(),
                    images,
                    label(),
                    "「" + applicantName + "」申请加入组织。",
                    "/dashboard/org-admin/applications",
                    avatarFallback));
        }
        return results;
    }

    private static String applicantName(GroupApplication application) {
        if (StringUtils.hasText(application.getNickname())) {
            return application.getNickname().trim();
        }
        if (StringUtils.hasText(application.getUsername())) {
            return application.getUsername().trim();
        }
        return "";
    }
}
