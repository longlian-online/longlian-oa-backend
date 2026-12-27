package online.longlian.app.usecase.notification.spec;

import online.longlian.app.usecase.notification.CollaborationNotificationRegistry;
import online.longlian.app.usecase.notification.CollaborationNotificationSpec;
import online.longlian.app.usecase.notification.EmailGroupingPolicy;

import lombok.RequiredArgsConstructor;
import online.longlian.app.mapper.DeletionRequestMapper;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.bo.notification.NotificationResolvedSourceBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceResultBO;
import online.longlian.app.pojo.entity.DeletionRequest;
import online.longlian.app.pojo.entity.Project;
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
public class DeletionRequestNotificationSpec implements CollaborationNotificationSpec {

    private final DeletionRequestMapper deletionRequestMapper;
    private final UserMapper userMapper;
    private final TaskNotificationQuerySupport querySupport;

    @Override
    public InboxNotificationKind kind() {
        return InboxNotificationKind.DELETION_REQUEST;
    }

    @Override
    public String label() {
        return "删除申请";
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
        List<DeletionRequest> requests = sourceIds.isEmpty() ? List.of() : deletionRequestMapper.selectBatchIds(sourceIds);
        Map<Long, DeletionRequest> byId = requests.stream()
                .collect(Collectors.toMap(DeletionRequest::getId, Function.identity()));
        List<Long> requesterIds = requests.stream()
                .filter(request -> orgId.equals(request.getOrgId()))
                .map(DeletionRequest::getRequesterId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, User> users = requesterIds.isEmpty() ? Map.of()
                : userMapper.selectBatchIds(requesterIds).stream()
                        .collect(Collectors.toMap(User::getId, Function.identity()));
        List<Long> projectIds = requests.stream()
                .filter(request -> orgId.equals(request.getOrgId()))
                .map(DeletionRequest::getProjectId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, Project> projects = querySupport.loadEnabledProjects(orgId, projectIds);

        Map<Long, NotificationResolvedSourceBO> results = new HashMap<>();
        for (Long id : sourceIds) {
            DeletionRequest request = byId.get(id);
            String requesterName = request == null ? null : displayName(users.get(request.getRequesterId()));
            if (request == null || !orgId.equals(request.getOrgId()) || requesterName == null
                    || request.getTargetType() == null || !StringUtils.hasText(request.getTargetTitle())) {
                results.put(id, CollaborationNotificationRegistry.unavailable(label()));
                continue;
            }
            String targetType = request.getTargetType().name();
            String targetTitle = request.getTargetTitle().trim();
            String targetNoun = "PROJECT".equals(targetType) ? "企划" : "项目";
            results.put(id, new NotificationResolvedSourceBO(
                    NotificationSourceResultBO.builder()
                            .requesterName(requesterName)
                            .targetType(targetType)
                            .targetTitle(targetTitle)
                            .build(),
                    querySupport.projectImages(projects.get(request.getProjectId())),
                    label(),
                    "「" + requesterName + "」申请删除" + targetNoun + "「" + targetTitle + "」。",
                    "/dashboard/org-admin/deletion-requests",
                    null));
        }
        return results;
    }

    private static String displayName(User user) {
        if (user != null && StringUtils.hasText(user.getNickname())) {
            return user.getNickname().trim();
        }
        if (user != null && StringUtils.hasText(user.getUsername())) {
            return user.getUsername().trim();
        }
        return null;
    }
}
