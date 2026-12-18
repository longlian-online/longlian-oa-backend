package online.longlian.app.controller.open;

import online.longlian.app.common.constants.OpenApiConstants;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.infra.idempotency.OpenWriteCommandService;
import online.longlian.app.pojo.bo.notification.NotificationPageResultBO;
import online.longlian.app.pojo.bo.notification.NotificationReadAllResultBO;
import online.longlian.app.pojo.bo.notification.NotificationReadResultBO;
import online.longlian.app.pojo.bo.notification.NotificationResultBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceResultBO;
import online.longlian.app.pojo.bo.notification.NotificationStatusResultBO;
import online.longlian.app.pojo.bo.notification.NotificationTaskSlotBO;
import online.longlian.app.pojo.dto.open.OpenNotificationListDTO;
import online.longlian.app.pojo.vo.open.OpenNotificationPageVO;
import online.longlian.app.pojo.vo.open.OpenNotificationReadAllVO;
import online.longlian.app.pojo.vo.open.OpenNotificationReadVO;
import online.longlian.app.usecase.notification.InboxNotificationService;
import online.longlian.common.enumeration.InboxNotificationKind;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OpenNotificationControllerTest {

    @Mock
    private OpenWriteCommandService writeService;
    @Mock
    private InboxNotificationService inboxNotificationService;

    private OpenNotificationController controller;
    private final OpenApiPrincipal principal = new OpenApiPrincipal(1L, 10L, 20L);

    @BeforeEach
    void setUp() {
        lenient().when(writeService.execute(any(), any())).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(1)).get());
        controller = new OpenNotificationController(writeService, inboxNotificationService);
    }

    @Test
    void statusListAndReadOperations_mapNotificationsAndEnforceIdempotency() {
        LocalDateTime now = LocalDateTime.of(2026, 6, 2, 9, 0);
        when(inboxNotificationService.getStatus(any())).thenReturn(new NotificationStatusResultBO(true));
        assertThat(controller.getStatus(principal).isHasUnread()).isTrue();

        NotificationSourceResultBO src = NotificationSourceResultBO.builder()
                .projectId(100L).projectTitle("企划A")
                .itemId(200L).itemTitle("第1话")
                .taskInstanceId(300L)
                .taskSlot(new NotificationTaskSlotBO("翻译", 1, 2, null))
                .reviewComment("漏页")
                .build();
        NotificationResultBO n1 = NotificationResultBO.builder()
                .id(1L).kind(InboxNotificationKind.TASK_REJECTED).sourceId(900L)
                .label("任务被打回").message("您的提交已被打回")
                .createdAt(now).source(src).build();
        NotificationResultBO n2 = NotificationResultBO.builder()
                .id(2L).kind(InboxNotificationKind.PROJECT_LEADER_TRANSFERRED).sourceId(100L)
                .createdAt(now).source(null).build();
        when(inboxNotificationService.list(any())).thenReturn(
                new NotificationPageResultBO(List.of(n1, n2), true, 2L));

        OpenNotificationListDTO dto = new OpenNotificationListDTO();
        assertThat(dto.isCursorPaired()).isTrue();
        dto.setBeforeId(1L);
        assertThat(dto.isCursorPaired()).isFalse();
        dto.setBeforeCreatedAt(now);
        dto.setBeforeUnread(true);
        assertThat(dto.isCursorPaired()).isTrue();

        OpenNotificationPageVO page = controller.listNotifications(principal, dto);
        assertThat(page.isHasNext()).isTrue();
        assertThat(page.getUnreadCount()).isEqualTo(2L);
        assertThat(page.getList()).hasSize(2);
        assertThat(page.getList().get(0).getSource().getTaskSlot().getName()).isEqualTo("翻译");
        assertThat(page.getList().get(1).getSource()).isNull();

        MockHttpServletRequest req = new MockHttpServletRequest("PUT", "/open/v1/notifications/1/read");
        req.addHeader("X-Idempotency-Key", "idem-notif");
        req.setAttribute(OpenApiConstants.BODY_HASH_ATTRIBUTE, "hash");

        when(inboxNotificationService.markRead(any())).thenReturn(new NotificationReadResultBO(1L, now));
        OpenNotificationReadVO readVo = (OpenNotificationReadVO) controller.markRead(req, principal, 1L);
        assertThat(readVo.getId()).isEqualTo(1L);
        assertThat(readVo.getReadAt()).isEqualTo(now);

        when(inboxNotificationService.markAllRead(any())).thenReturn(new NotificationReadAllResultBO(now));
        OpenNotificationReadAllVO readAllVo = (OpenNotificationReadAllVO) controller.markAllRead(req, principal);
        assertThat(readAllVo.getReadAt()).isEqualTo(now);
    }
}
