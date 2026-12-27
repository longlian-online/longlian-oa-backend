package online.longlian.app.usecase.notification;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.pojo.bo.notification.CollaborationNotificationKindMetaBO;
import online.longlian.app.pojo.bo.notification.NotificationListParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationPageResultBO;
import online.longlian.app.pojo.bo.notification.NotificationReadAllParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationReadAllResultBO;
import online.longlian.app.pojo.bo.notification.NotificationReadBySourceParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationReadBySourceResultBO;
import online.longlian.app.pojo.bo.notification.NotificationReadParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationReadResultBO;
import online.longlian.app.pojo.bo.notification.NotificationResolvedSourceBO;
import online.longlian.app.pojo.bo.notification.NotificationResultBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceRefBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceResolveParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationStatusParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationStatusResultBO;
import online.longlian.app.pojo.bo.common.ResourceReadUrlGetResultBO;
import online.longlian.app.infra.storage.ImageResizePreset;
import online.longlian.app.infra.storage.ResourceService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import online.longlian.app.mapper.UserNotificationMapper;
import online.longlian.app.pojo.bo.notification.NotificationBatchCreateParamsBO;
import online.longlian.app.pojo.entity.UserNotification;
import online.longlian.common.enumeration.InboxNotificationKind;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@RequiredArgsConstructor
@Service
public class InboxNotificationService {
    private final UserNotificationMapper userNotificationMapper;
    private final NotificationSourceResolver sourceResolver;
    private final CollaborationNotificationRegistry collaborationNotificationRegistry;
    private final ResourceService resourceService;
    private final Clock clock;
    private final InboxEmailOutboxWriter inboxEmailOutboxWriter;

    public List<CollaborationNotificationKindMetaBO> listCollaborationKinds() {
        return collaborationNotificationRegistry.listKinds();
    }

    public NotificationStatusResultBO getStatus(NotificationStatusParamsBO params) {
        UserNotification unread = userNotificationMapper.selectOne(inbox(params.getOrgId(), params.getUserId())
                .select(UserNotification::getId).isNull(UserNotification::getReadAt).last("LIMIT 1"));
        return new NotificationStatusResultBO(unread != null);
    }

    public NotificationPageResultBO list(NotificationListParamsBO params) {
        LambdaQueryWrapper<UserNotification> query = inbox(params.getOrgId(), params.getUserId());
        if (params.getBeforeCreatedAt() != null) {
            LocalDateTime createdAt = params.getBeforeCreatedAt();
            Long beforeId = params.getBeforeId();
            if (Boolean.TRUE.equals(params.getBeforeUnread())) {
                query.and(cursor -> cursor.and(unread -> unread.isNull(UserNotification::getReadAt)
                                .and(older -> older.lt(UserNotification::getCreatedAt, createdAt)
                                        .or(same -> same.eq(UserNotification::getCreatedAt, createdAt)
                                                .lt(UserNotification::getId, beforeId))))
                        .or(read -> read.isNotNull(UserNotification::getReadAt)));
            } else {
                query.isNotNull(UserNotification::getReadAt)
                        .and(older -> older.lt(UserNotification::getCreatedAt, createdAt)
                                .or(same -> same.eq(UserNotification::getCreatedAt, createdAt)
                                        .lt(UserNotification::getId, beforeId)));
            }
        }
        List<UserNotification> rows = userNotificationMapper.selectList(query.last(
                "ORDER BY (read_at IS NULL) DESC, created_at DESC, id DESC LIMIT 21"));
        boolean hasNext = rows.size() > 20;
        List<UserNotification> page = hasNext ? rows.subList(0, 20) : rows;
        long unreadCount = userNotificationMapper.selectCount(inbox(params.getOrgId(), params.getUserId())
                .isNull(UserNotification::getReadAt));
        Map<Long, NotificationResolvedSourceBO> sources = sourceResolver.resolve(new NotificationSourceResolveParamsBO(
                params.getOrgId(), page.stream().map(row -> new NotificationSourceRefBO(
                        row.getId(), row.getKind(), row.getSourceId())).toList()));
        List<Long> imageIds = sources.values().stream().flatMap(source -> source.getImageResourceIds().stream())
                .distinct().toList();
        Map<Long, ResourceReadUrlGetResultBO> images = imageIds.isEmpty() ? Map.of()
                : resourceService.getResourceReadUrls(imageIds);
        List<NotificationResultBO> list = page.stream().map(row -> {
            NotificationResolvedSourceBO source = sources.get(row.getId());
            // 入组申请的图片仅来自已校验组织的申请人头像，资源仍归属于申请人原组织。
            String thumbnail = source.getImageResourceIds().stream().map(images::get)
                    .filter(image -> image != null && (row.getKind() == InboxNotificationKind.JOIN_APPLICATION
                            || params.getOrgId().equals(image.getOrganizationId())))
                    .map(ResourceReadUrlGetResultBO::getUrl).filter(url -> url != null && !url.isBlank())
                    .findFirst().orElse(null);
            return new NotificationResultBO(row.getId(), row.getKind(), row.getSourceId(), row.getCreatedAt(),
                    row.getReadAt(), source.getSource(), ImageResizePreset.THUMBNAIL.apply(thumbnail),
                    source.getLabel(), source.getMessage(), source.getTargetPath(), source.getAvatarFallback());
        }).toList();
        return new NotificationPageResultBO(list, hasNext, unreadCount);
    }

    @Transactional(rollbackFor = Exception.class)
    public NotificationReadResultBO markRead(NotificationReadParamsBO params) {
        UserNotification row = userNotificationMapper.selectOne(inbox(params.getOrgId(), params.getUserId())
                .eq(UserNotification::getId, params.getId()).last("FOR UPDATE"));
        if (row == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "通知不存在");
        }
        if (row.getReadAt() != null) {
            return new NotificationReadResultBO(row.getId(), row.getReadAt());
        }
        LocalDateTime now = LocalDateTime.now(clock).withNano(0);
        userNotificationMapper.update(null, new LambdaUpdateWrapper<UserNotification>()
                .eq(UserNotification::getId, row.getId()).set(UserNotification::getReadAt, now)
                .set(UserNotification::getUpdatedAt, now));
        return new NotificationReadResultBO(row.getId(), now);
    }

    @Transactional(rollbackFor = Exception.class)
    public NotificationReadAllResultBO markAllRead(NotificationReadAllParamsBO params) {
        LocalDateTime now = LocalDateTime.now(clock).withNano(0);
        userNotificationMapper.update(null, new LambdaUpdateWrapper<UserNotification>()
                .eq(UserNotification::getOrgId, params.getOrgId())
                .eq(UserNotification::getRecipientUserId, params.getUserId())
                .isNull(UserNotification::getReadAt).set(UserNotification::getReadAt, now)
                .set(UserNotification::getUpdatedAt, now));
        return new NotificationReadAllResultBO(now);
    }

    @Transactional(rollbackFor = Exception.class)
    public NotificationReadBySourceResultBO markReadBySource(NotificationReadBySourceParamsBO params) {
        LocalDateTime now = LocalDateTime.now(clock).withNano(0);
        userNotificationMapper.markUnreadBySource(
                params.getOrgId(), params.getUserId(), params.getKind(), params.getSourceId(), now);
        return new NotificationReadBySourceResultBO(now);
    }

    private LambdaQueryWrapper<UserNotification> inbox(Long orgId, Long userId) {
        return new LambdaQueryWrapper<UserNotification>().eq(UserNotification::getOrgId, orgId)
                .eq(UserNotification::getRecipientUserId, userId);
    }

    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void createBatch(NotificationBatchCreateParamsBO params) {
        Long actorUserId = params.getActorUserId();
        List<UserNotification> notifications = params.getNotifications().stream()
                .filter(notification -> actorUserId == null
                        || !Objects.equals(notification.getRecipientUserId(), actorUserId))
                .map(notification -> UserNotification.builder()
                        .orgId(params.getOrgId())
                        .recipientUserId(notification.getRecipientUserId())
                        .kind(notification.getKind())
                        .sourceId(notification.getSourceId())
                        .triggerId(notification.getTriggerId())
                        .createdAt(notification.getCreatedAt())
                        .updatedAt(notification.getCreatedAt())
                        .build())
                .toList();
        if (notifications.isEmpty()) {
            return;
        }
        for (UserNotification notification : notifications) {
            userNotificationMapper.insert(notification);
        }
        if (notifications.stream().anyMatch(notification -> notification.getId() == null)) {
            throw new IllegalStateException("站内通知未生成ID");
        }
        inboxEmailOutboxWriter.enqueue(params.getOrgId(), notifications);
    }
}
