package online.longlian.app.usecase.notification.spec;

import online.longlian.app.usecase.notification.CollaborationNotificationRegistry;
import online.longlian.app.usecase.notification.CollaborationNotificationSpec;

import lombok.RequiredArgsConstructor;
import online.longlian.app.pojo.bo.notification.NotificationResolvedSourceBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceResultBO;
import online.longlian.app.pojo.entity.Project;
import online.longlian.common.enumeration.InboxNotificationKind;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class ProjectLeaderTransferredNotificationSpec implements CollaborationNotificationSpec {

    private final TaskNotificationQuerySupport querySupport;

    @Override
    public InboxNotificationKind kind() {
        return InboxNotificationKind.PROJECT_LEADER_TRANSFERRED;
    }

    @Override
    public String label() {
        return "负责人转移";
    }

    @Override
    public String preferenceHint() {
        return "有人将企划负责人转移给你时发送邮件。";
    }

    @Override
    public Map<Long, NotificationResolvedSourceBO> resolve(Long orgId, List<Long> sourceIds) {
        Map<Long, Project> projects = querySupport.loadEnabledProjects(orgId, sourceIds);
        Map<Long, NotificationResolvedSourceBO> results = new HashMap<>();
        for (Long id : sourceIds) {
            Project project = projects.get(id);
            if (project == null) {
                results.put(id, CollaborationNotificationRegistry.unavailable(label()));
                continue;
            }
            results.put(id, new NotificationResolvedSourceBO(
                    NotificationSourceResultBO.builder()
                            .projectId(project.getId())
                            .projectTitle(project.getTitle())
                            .build(),
                    querySupport.projectImages(project),
                    label(),
                    "你已成为企划「" + project.getTitle() + "」的负责人。",
                    "/dashboard/planning/" + project.getId(),
                    null));
        }
        return results;
    }
}
