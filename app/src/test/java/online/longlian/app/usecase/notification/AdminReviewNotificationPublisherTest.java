package online.longlian.app.usecase.notification;

import online.longlian.app.service.organization.OrganizationMembershipService;
import online.longlian.common.enumeration.InboxNotificationKind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ExtendWith(MockitoExtension.class)
class AdminReviewNotificationPublisherTest {

    @Mock
    private OrganizationMembershipService organizationMembershipService;
    @Mock
    private InboxNotificationService inboxNotificationService;

    @Test
    void shouldRejectNullSourceId() {
        AdminReviewNotificationPublisher publisher = new AdminReviewNotificationPublisher(
                organizationMembershipService, inboxNotificationService);
        assertThatThrownBy(() -> publisher.publish(1L, InboxNotificationKind.JOIN_APPLICATION, null, LocalDateTime.now()))
                .isInstanceOf(IllegalStateException.class);
    }
}
