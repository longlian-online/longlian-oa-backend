package online.longlian.app.usecase.notification.spec;

import online.longlian.app.pojo.bo.notification.NotificationResolvedSourceBO;
import online.longlian.app.pojo.entity.Project;
import online.longlian.common.enumeration.InboxNotificationKind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProjectMaintainerNotificationSpecTest {

    @Mock
    private TaskNotificationQuerySupport querySupport;

    @Test
    void grantedAndRevokedSpecsResolveEnabledAndMissingProjects() {
        Project project = Project.builder().id(10L).orgId(1L).title("测试企划").build();
        when(querySupport.loadEnabledProjects(1L, List.of(10L, 99L))).thenReturn(Map.of(10L, project));
        when(querySupport.projectImages(project)).thenReturn(List.of());

        ProjectMaintainerGrantedNotificationSpec grantedSpec = new ProjectMaintainerGrantedNotificationSpec(querySupport);
        assertThat(grantedSpec.kind()).isEqualTo(InboxNotificationKind.PROJECT_MAINTAINER_GRANTED);
        assertThat(grantedSpec.label()).isEqualTo("企划维护者任命");
        assertThat(grantedSpec.preferenceHint()).isNotBlank();
        Map<Long, NotificationResolvedSourceBO> granted = grantedSpec.resolve(1L, List.of(10L, 99L));
        assertThat(granted.get(10L).getMessage()).contains("测试企划").contains("任命");
        assertThat(granted.get(10L).getTargetPath()).isEqualTo("/dashboard/planning/10");
        assertThat(granted.get(99L).getTargetPath()).isNull();

        ProjectMaintainerRevokedNotificationSpec revokedSpec = new ProjectMaintainerRevokedNotificationSpec(querySupport);
        assertThat(revokedSpec.kind()).isEqualTo(InboxNotificationKind.PROJECT_MAINTAINER_REVOKED);
        assertThat(revokedSpec.label()).isEqualTo("企划维护者移除");
        assertThat(revokedSpec.preferenceHint()).isNotBlank();
        Map<Long, NotificationResolvedSourceBO> revoked = revokedSpec.resolve(1L, List.of(10L, 99L));
        assertThat(revoked.get(10L).getMessage()).contains("测试企划").contains("移除");
        assertThat(revoked.get(10L).getTargetPath()).isEqualTo("/dashboard/planning/10");
        assertThat(revoked.get(99L).getTargetPath()).isNull();
    }
}
