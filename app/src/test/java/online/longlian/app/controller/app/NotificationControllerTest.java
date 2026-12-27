package online.longlian.app.controller.app;

import online.longlian.app.common.resolver.SessionContext;
import online.longlian.app.pojo.bo.notification.NotificationReadBySourceParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationReadBySourceResultBO;
import online.longlian.app.pojo.dto.app.NotificationReadBySourceDTO;
import online.longlian.app.pojo.vo.app.NotificationReadBySourceVO;
import online.longlian.app.usecase.notification.InboxNotificationService;
import online.longlian.common.enumeration.InboxNotificationKind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationControllerTest {

    @Mock
    private InboxNotificationService inboxNotificationService;

    @Test
    void shouldDelegateReadBySourceWithSessionScope() {
        LocalDateTime readAt = LocalDateTime.of(2026, 12, 27, 23, 15, 0);
        when(inboxNotificationService.markReadBySource(any()))
                .thenReturn(new NotificationReadBySourceResultBO(readAt));

        NotificationController controller = new NotificationController(inboxNotificationService);
        SessionContext session = new SessionContext(7L, 8L);
        NotificationReadBySourceDTO dto = new NotificationReadBySourceDTO(
                InboxNotificationKind.DELETION_REQUEST, 56L);

        NotificationReadBySourceVO vo = controller.readBySource(session, dto);

        assertThat(vo.getReadAt()).isEqualTo(readAt);
        ArgumentCaptor<NotificationReadBySourceParamsBO> captor =
                ArgumentCaptor.forClass(NotificationReadBySourceParamsBO.class);
        verify(inboxNotificationService).markReadBySource(captor.capture());
        assertThat(captor.getValue().getUserId()).isEqualTo(7L);
        assertThat(captor.getValue().getOrgId()).isEqualTo(8L);
        assertThat(captor.getValue().getKind()).isEqualTo(InboxNotificationKind.DELETION_REQUEST);
        assertThat(captor.getValue().getSourceId()).isEqualTo(56L);
    }
}
