package online.longlian.app.usecase.notification;

import online.longlian.app.common.exception.AppException;
import online.longlian.app.mapper.UserNotificationMapper;
import online.longlian.app.pojo.bo.notification.NotificationBatchCreateParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationCreateBO;
import online.longlian.app.pojo.bo.notification.NotificationListParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationReadParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationResolvedSourceBO;
import online.longlian.app.pojo.bo.notification.NotificationResultBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceResultBO;
import online.longlian.app.pojo.bo.notification.NotificationStatusParamsBO;
import online.longlian.app.pojo.bo.common.ResourceReadUrlGetResultBO;
import online.longlian.app.pojo.entity.UserNotification;
import online.longlian.app.infra.storage.ResourceService;
import online.longlian.common.enumeration.InboxNotificationKind;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.*;
import java.util.List;
import java.util.Map;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InboxNotificationServiceTest {
    @Mock UserNotificationMapper mapper;
    @Mock NotificationSourceResolver resolver;
    @Mock CollaborationNotificationRegistry registry;
    @Mock ResourceService resources;
    @Mock InboxEmailOutboxWriter writer;
    final Clock clock = Clock.fixed(Instant.parse("2026-10-22T12:00:00Z"), ZoneOffset.UTC);
    InboxNotificationService service;

    @BeforeEach
    void setUp() {
        service = new InboxNotificationService(mapper, resolver, registry, resources, clock, writer);
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(
                new org.apache.ibatis.builder.MapperBuilderAssistant(new com.baomidou.mybatisplus.core.MybatisConfiguration(), ""),
                UserNotification.class);
    }

    @Test
    void shouldKeepOriginalReadTimeOnRepeatedReadWithoutResolvingSource() {
        var original = LocalDateTime.of(2026,10,20,1,2,3);
        when(mapper.selectOne(any())).thenReturn(UserNotification.builder().id(7L).readAt(original).build());
        assertThat(service.markRead(new NotificationReadParamsBO(1L,2L,7L)).getReadAt()).isEqualTo(original);
        verify(mapper,never()).update(isNull(),any());
        verifyNoInteractions(resolver,resources);
    }

    @Test
    void shouldRejectUnavailableInboxRowWithoutResolvingSource() {
        when(mapper.selectOne(any())).thenReturn(null);
        assertThatThrownBy(() -> service.markRead(new NotificationReadParamsBO(1L,2L,7L)))
                .isInstanceOf(AppException.class).hasMessage("通知不存在");
        verify(mapper,never()).update(isNull(),any());
        verifyNoInteractions(resolver,resources);
    }

    @Test
    void shouldMarkUnreadRowEvenWhenSourceIsUnavailable() {
        when(mapper.selectOne(any())).thenReturn(UserNotification.builder().id(7L).build());
        assertThat(service.markRead(new NotificationReadParamsBO(1L,2L,7L)).getReadAt())
                .isEqualTo(LocalDateTime.now(clock));
        verifyNoInteractions(resolver,resources);
    }

    @Test
    void shouldMarkUnreadRowsBySourceIdempotently() {
        LocalDateTime expectedNow = LocalDateTime.now(clock).withNano(0);
        when(mapper.markUnreadBySource(any(), any(), any(), any(), any())).thenCallRealMethod();
        when(mapper.update(isNull(), any())).thenReturn(1);
        var result = service.markReadBySource(new online.longlian.app.pojo.bo.notification.NotificationReadBySourceParamsBO(
                1L, 2L, InboxNotificationKind.DELETION_REQUEST, 56L));

        assertThat(result.getReadAt()).isEqualTo(expectedNow);
        verify(mapper).markUnreadBySource(2L, 1L, InboxNotificationKind.DELETION_REQUEST, 56L, expectedNow);
        verify(mapper).update(isNull(), any());
        verifyNoInteractions(resolver, resources);
    }

    @Test
    void shouldCheckStatusWithoutLoadingContentOrCountingInbox() {
        when(mapper.selectOne(any())).thenReturn(UserNotification.builder().id(7L).build(), null);
        assertThat(service.getStatus(new NotificationStatusParamsBO(1L,2L)).isHasUnread()).isTrue();
        assertThat(service.getStatus(new NotificationStatusParamsBO(1L,2L)).isHasUnread()).isFalse();
        verify(mapper,never()).selectCount(any());
        verifyNoInteractions(resolver,resources);
    }

    @Test
    void shouldSignPageImagesOnceAndChooseFirstReadableImageInCurrentOrganization() {
        when(mapper.selectList(any())).thenReturn(List.of(row(1L),row(2L),row(3L)));
        when(mapper.selectCount(any())).thenReturn(3L);
        when(resolver.resolve(any())).thenReturn(Map.of(
                1L,source(List.of(10L,11L)),2L,source(List.of(10L,12L)),3L,source(List.of(13L))));
        when(resources.getResourceReadUrls(anyList())).thenReturn(Map.of(
                10L,new ResourceReadUrlGetResultBO("https://wrong.example/img",99L,"wrong"),
                11L,new ResourceReadUrlGetResultBO("https://cdn.example/cover?sign=ok",2L,"cover"),
                12L,new ResourceReadUrlGetResultBO("http://localhost/local?key=thumb",2L,"thumb")));
        var page=service.list(new NotificationListParamsBO(1L,2L,null,null,null));
        assertThat(page.getList()).extracting(NotificationResultBO::getThumbnailUrl).containsExactly(
                "https://cdn.example/cover?sign=ok&eo-img.resize=w/144/h/144",
                "http://localhost/local?key=thumb&eo-img.resize=w/144/h/144",null);
        verify(resources).getResourceReadUrls(anyList());
    }

    @Test
    void shouldAllowApplicantAvatarFromOriginalOrganizationOnlyForJoinNotification() {
        UserNotification join = row(1L);
        join.setKind(InboxNotificationKind.JOIN_APPLICATION);
        UserNotification deletion = row(2L);
        deletion.setKind(InboxNotificationKind.DELETION_REQUEST);
        when(mapper.selectList(any())).thenReturn(List.of(join, deletion, row(3L)));
        when(mapper.selectCount(any())).thenReturn(3L);
        when(resolver.resolve(any())).thenReturn(Map.of(
                1L, source(List.of(10L)), 2L, source(List.of(10L)), 3L, source(List.of(10L))));
        when(resources.getResourceReadUrls(anyList())).thenReturn(Map.of(
                10L, new ResourceReadUrlGetResultBO("https://cdn.example/avatar.png", 99L, "avatar")));

        var page = service.list(new NotificationListParamsBO(1L, 2L, null, null, null));

        assertThat(page.getList()).extracting(NotificationResultBO::getThumbnailUrl).containsExactly(
                "https://cdn.example/avatar.png?eo-img.resize=w/144/h/144", null, null);
    }

    @Test
    void shouldNotMaskImageSigningFailureAsEmptyThumbnail() {
        when(mapper.selectList(any())).thenReturn(List.of(row(1L)));
        when(mapper.selectCount(any())).thenReturn(1L);
        when(resolver.resolve(any())).thenReturn(Map.of(1L,source(List.of(10L))));
        when(resources.getResourceReadUrls(anyList())).thenThrow(new IllegalStateException("signer unavailable"));
        assertThatThrownBy(() -> service.list(new NotificationListParamsBO(1L,2L,null,null,null)))
                .isInstanceOf(IllegalStateException.class).hasMessage("signer unavailable");
    }

    @Test
    void shouldNotEnqueueWhenNothingWasNotified() {
        service.createBatch(new NotificationBatchCreateParamsBO(1L, 1L, List.of()));
        verifyNoInteractions(mapper, writer);
    }

    @Test
    void shouldSkipSelfTriggeredNotificationsWhenAllFiltered() {
        service.createBatch(new NotificationBatchCreateParamsBO(1L, 4L, List.of(created(4L))));
        verifyNoInteractions(mapper, writer);
    }

    @Test
    void shouldFilterOutSelfTriggeredNotificationWhileKeepingOtherRecipients() {
        var nextId = new java.util.concurrent.atomic.AtomicLong(21);
        doAnswer(invocation -> {
            UserNotification row = invocation.getArgument(0);
            row.setId(nextId.getAndIncrement());
            return 1;
        }).when(mapper).insert(any(UserNotification.class));

        service.createBatch(new NotificationBatchCreateParamsBO(8L, 4L, List.of(created(4L), created(5L))));

        verify(writer).enqueue(eq(8L), argThat(rows -> rows.size() == 1
                && rows.getFirst().getRecipientUserId().equals(5L)
                && rows.getFirst().getId().equals(21L)));
    }

    @Test
    void shouldRejectMissingNotificationIdsWithoutEnqueue() {
        when(mapper.insert(any(UserNotification.class))).thenReturn(1);
        assertThatThrownBy(() -> service.createBatch(new NotificationBatchCreateParamsBO(1L, null, List.of(created()))))
                .isInstanceOf(IllegalStateException.class).hasMessage("站内通知未生成ID");
        verifyNoInteractions(writer);
    }

    @Test
    void shouldEnqueueNotificationsAfterIdsAreGenerated() {
        var nextId = new java.util.concurrent.atomic.AtomicLong(11);
        doAnswer(invocation -> {
            UserNotification row = invocation.getArgument(0);
            row.setId(nextId.getAndIncrement());
            return 1;
        }).when(mapper).insert(any(UserNotification.class));
        service.createBatch(new NotificationBatchCreateParamsBO(8L, null, List.of(created(), created())));
        verify(writer).enqueue(eq(8L), argThat(rows -> rows.stream().map(UserNotification::getId).toList().equals(List.of(11L, 12L))));
    }

    private NotificationCreateBO created() {
        return created(4L);
    }

    private NotificationCreateBO created(Long recipientUserId) {
        return NotificationCreateBO.builder().recipientUserId(recipientUserId).kind(InboxNotificationKind.TASK_READY)
                .sourceId(202L).triggerId(9L).createdAt(LocalDateTime.now(clock)).build();
    }

    private UserNotification row(Long id) {
        return UserNotification.builder().id(id).kind(InboxNotificationKind.TASK_READY).sourceId(7L)
                .createdAt(LocalDateTime.now(clock)).build();
    }
    private NotificationResolvedSourceBO source(List<Long> images) {
        return new NotificationResolvedSourceBO(new NotificationSourceResultBO(1L,"企划",7L,"项目",null),images);
    }
}
