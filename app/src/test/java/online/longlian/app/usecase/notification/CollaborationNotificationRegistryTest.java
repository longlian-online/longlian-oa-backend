package online.longlian.app.usecase.notification;

import online.longlian.app.pojo.bo.notification.CollaborationNotificationKindMetaBO;
import online.longlian.app.pojo.bo.notification.NotificationResolvedSourceBO;
import online.longlian.app.usecase.notification.spec.DeletionRequestNotificationSpec;
import online.longlian.app.usecase.notification.spec.ItemCompletedNotificationSpec;
import online.longlian.app.usecase.notification.spec.JoinApplicationNotificationSpec;
import online.longlian.app.usecase.notification.spec.ProjectLeaderTransferredNotificationSpec;
import online.longlian.app.usecase.notification.spec.TaskAssignedNotificationSpec;
import online.longlian.app.usecase.notification.spec.TaskCompletedNotificationSpec;
import online.longlian.app.usecase.notification.spec.TaskNotificationQuerySupport;
import online.longlian.app.usecase.notification.spec.TaskReadyNotificationSpec;
import online.longlian.app.usecase.notification.spec.TaskRejectedNotificationSpec;
import online.longlian.common.enumeration.InboxNotificationKind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ExtendWith(MockitoExtension.class)
class CollaborationNotificationRegistryTest {

    @Mock private TaskNotificationQuerySupport querySupport;
    @Mock private online.longlian.app.mapper.TaskSubmissionMapper submissions;
    @Mock private online.longlian.app.mapper.GroupApplicationMapper applications;
    @Mock private online.longlian.app.mapper.DeletionRequestMapper deletions;
    @Mock private online.longlian.app.mapper.UserMapper users;

    @Test
    void shouldFailWhenAnyEnumKindMissing() {
        assertThatThrownBy(() -> new CollaborationNotificationRegistry(List.of(new TaskReadyNotificationSpec(querySupport))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("缺少 Spec");
    }

    @Test
    void shouldFailWhenDuplicateKindRegistered() {
        CollaborationNotificationSpec first = new TaskReadyNotificationSpec(querySupport);
        CollaborationNotificationSpec duplicate = new TaskReadyNotificationSpec(querySupport);
        assertThatThrownBy(() -> new CollaborationNotificationRegistry(List.of(first, duplicate)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("重复 Spec");
    }

    @Test
    void shouldFailWhenSpecHasNullKind() {
        CollaborationNotificationSpec nullSpec = new CollaborationNotificationSpec() {
            @Override
            public InboxNotificationKind kind() {
                return null;
            }

            @Override
            public String label() {
                return "x";
            }

            @Override
            public String preferenceHint() {
                return "x";
            }

            @Override
            public Map<Long, NotificationResolvedSourceBO> resolve(Long orgId, List<Long> sourceIds) {
                return Map.of();
            }
        };
        assertThatThrownBy(() -> new CollaborationNotificationRegistry(List.of(nullSpec)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("缺少类型");
    }

    @Test
    void shouldListAllKindsInEnumOrder() {
        CollaborationNotificationRegistry registry = new CollaborationNotificationRegistry(List.of(
                new TaskReadyNotificationSpec(querySupport),
                new TaskAssignedNotificationSpec(querySupport),
                new TaskRejectedNotificationSpec(submissions, querySupport),
                new ItemCompletedNotificationSpec(querySupport),
                new JoinApplicationNotificationSpec(applications, users),
                new DeletionRequestNotificationSpec(deletions, users, querySupport),
                new ProjectLeaderTransferredNotificationSpec(querySupport),
                new TaskCompletedNotificationSpec(querySupport),
                new online.longlian.app.usecase.notification.spec.ProjectMaintainerGrantedNotificationSpec(querySupport),
                new online.longlian.app.usecase.notification.spec.ProjectMaintainerRevokedNotificationSpec(querySupport)));

        List<CollaborationNotificationKindMetaBO> kinds = registry.listKinds();
        assertThat(kinds).hasSize(InboxNotificationKind.values().length);
        assertThat(kinds).extracting(CollaborationNotificationKindMetaBO::getKind)
                .containsExactlyElementsOf(Arrays.asList(InboxNotificationKind.values()));
        assertThat(kinds).allSatisfy(meta -> {
            assertThat(meta.getLabel()).isNotBlank();
            assertThat(meta.getHint()).isNotBlank();
        });
        assertThat(registry.emailGroupingPolicy(InboxNotificationKind.JOIN_APPLICATION))
                .isEqualTo(EmailGroupingPolicy.SHARED_TO);
        assertThat(registry.emailGroupingPolicy(InboxNotificationKind.DELETION_REQUEST))
                .isEqualTo(EmailGroupingPolicy.SHARED_TO);
        assertThat(registry.emailGroupingPolicy(InboxNotificationKind.TASK_READY))
                .isEqualTo(EmailGroupingPolicy.INDIVIDUAL);
        assertThat(registry.emailGroupingPolicy(null))
                .isEqualTo(EmailGroupingPolicy.INDIVIDUAL);
    }
}
