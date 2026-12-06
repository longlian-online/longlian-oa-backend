package online.longlian.app.usecase.notification;

import online.longlian.app.common.enumeration.OrgPermission;
import online.longlian.app.pojo.bo.notification.NotificationBatchCreateParamsBO;
import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.app.service.rbac.OrgRbacService;
import online.longlian.common.enumeration.InboxNotificationKind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminReviewNotificationPublisherTest {

    @Mock
    private OrganizationMembershipService organizationMembershipService;
    @Mock
    private OrgRbacService orgRbacService;
    @Mock
    private InboxNotificationService inboxNotificationService;

    @Test
    void shouldRejectNullSourceId() {
        AdminReviewNotificationPublisher publisher = new AdminReviewNotificationPublisher(
                organizationMembershipService, orgRbacService, inboxNotificationService);
        assertThatThrownBy(() -> publisher.publish(1L, InboxNotificationKind.JOIN_APPLICATION, null, LocalDateTime.now(), null))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldRouteJoinApplicationToApplicationReviewers() {
        AdminReviewNotificationPublisher publisher = new AdminReviewNotificationPublisher(
                organizationMembershipService, orgRbacService, inboxNotificationService);
        when(orgRbacService.listEnabledMemberUserIdsWithPermission(10L, OrgPermission.APPLICATIONS))
                .thenReturn(List.of(1L, 3L));

        LocalDateTime now = LocalDateTime.of(2026, 12, 6, 6, 0);
        publisher.publish(10L, InboxNotificationKind.JOIN_APPLICATION, 88L, now, null);

        ArgumentCaptor<NotificationBatchCreateParamsBO> captor = ArgumentCaptor.forClass(NotificationBatchCreateParamsBO.class);
        verify(inboxNotificationService).createBatch(captor.capture());
        assertThat(captor.getValue().getActorUserId()).isNull();
        assertThat(captor.getValue().getNotifications()).extracting("recipientUserId").containsExactly(1L, 3L);
    }

    @Test
    void shouldRouteDeletionRequestToDeletionReviewersExcludingRequester() {
        AdminReviewNotificationPublisher publisher = new AdminReviewNotificationPublisher(
                organizationMembershipService, orgRbacService, inboxNotificationService);
        when(orgRbacService.listEnabledMemberUserIdsWithPermission(10L, OrgPermission.DELETION_REQUESTS))
                .thenReturn(List.of(1L, 4L));

        LocalDateTime now = LocalDateTime.of(2026, 12, 6, 6, 0);
        publisher.publish(10L, InboxNotificationKind.DELETION_REQUEST, 99L, now, 1L);

        ArgumentCaptor<NotificationBatchCreateParamsBO> captor = ArgumentCaptor.forClass(NotificationBatchCreateParamsBO.class);
        verify(inboxNotificationService).createBatch(captor.capture());
        assertThat(captor.getValue().getActorUserId()).isEqualTo(1L);
        assertThat(captor.getValue().getNotifications()).extracting("recipientUserId").containsExactly(4L);
    }

    @Test
    void shouldFallbackToEnabledAdministratorsForOtherKinds() {
        AdminReviewNotificationPublisher publisher = new AdminReviewNotificationPublisher(
                organizationMembershipService, orgRbacService, inboxNotificationService);
        when(organizationMembershipService.listEnabledAdministratorIds(10L)).thenReturn(List.of(7L));

        LocalDateTime now = LocalDateTime.of(2026, 12, 6, 6, 0);
        publisher.publish(10L, InboxNotificationKind.ITEM_COMPLETED, 55L, now, 99L);

        ArgumentCaptor<NotificationBatchCreateParamsBO> captor = ArgumentCaptor.forClass(NotificationBatchCreateParamsBO.class);
        verify(inboxNotificationService).createBatch(captor.capture());
        assertThat(captor.getValue().getActorUserId()).isEqualTo(99L);
        assertThat(captor.getValue().getNotifications()).extracting("recipientUserId").containsExactly(7L);
    }
}
