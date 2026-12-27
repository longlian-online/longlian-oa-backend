package online.longlian.app.controller.app;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.annotation.UserSession;
import online.longlian.app.common.enumeration.OrganizationDeclaration;
import online.longlian.app.common.resolver.SessionContext;
import online.longlian.app.pojo.bo.notification.NotificationListParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationReadAllParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationReadBySourceParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationReadParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationResultBO;
import online.longlian.app.pojo.bo.notification.NotificationStatusParamsBO;
import online.longlian.app.pojo.dto.app.NotificationListDTO;
import online.longlian.app.pojo.dto.app.NotificationReadBySourceDTO;
import online.longlian.app.pojo.vo.app.*;
import online.longlian.app.usecase.notification.InboxNotificationService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/app/notifications")
@RequiredArgsConstructor
@Validated
@Tag(name = "站内通知接口")
public class NotificationController {
    private final InboxNotificationService inboxNotificationService;

    @GetMapping("/collaboration-kinds")
    @Operation(summary = "获取可配置的协作通知类型目录")
    public List<CollaborationNotificationKindVO> collaborationKinds(
            @UserSession(OrganizationDeclaration.NONE) SessionContext session) {
        return inboxNotificationService.listCollaborationKinds().stream()
                .map(meta -> new CollaborationNotificationKindVO(
                        meta.getKind().name(), meta.getLabel(), meta.getHint()))
                .toList();
    }

    @GetMapping("/status")
    @Operation(summary = "检查当前收件箱是否有未读通知")
    public NotificationStatusVO status(@UserSession(OrganizationDeclaration.REQUIRED) SessionContext session) {
        var result = inboxNotificationService.getStatus(new NotificationStatusParamsBO(session.userId(), session.orgId()));
        return new NotificationStatusVO(result.isHasUnread());
    }

    @GetMapping
    @Operation(summary = "按游标读取最新 20 条通知及当前来源内容")
    public NotificationPageVO list(@UserSession(OrganizationDeclaration.REQUIRED) SessionContext session,
                                    @Valid @ModelAttribute NotificationListDTO dto) {
        var result = inboxNotificationService.list(new NotificationListParamsBO(session.userId(), session.orgId(),
                dto.getBeforeCreatedAt(), dto.getBeforeId(), dto.getBeforeUnread()));
        return new NotificationPageVO(result.getList().stream().map(this::toVO).toList(),
                result.isHasNext(), result.getUnreadCount());
    }

    @PutMapping("/{id}/read")
    @Operation(summary = "标记当前收件箱的单条通知已读")
    public NotificationReadVO read(@UserSession(OrganizationDeclaration.REQUIRED) SessionContext session,
                                    @PathVariable @Positive Long id) {
        var result = inboxNotificationService.markRead(new NotificationReadParamsBO(session.userId(), session.orgId(), id));
        return new NotificationReadVO(result.getId(), result.getReadAt());
    }

    @PutMapping("/read-all")
    @Operation(summary = "将当前组织完整收件箱全部标为已读")
    public NotificationReadAllVO readAll(@UserSession(OrganizationDeclaration.REQUIRED) SessionContext session) {
        var result = inboxNotificationService.markAllRead(new NotificationReadAllParamsBO(session.userId(), session.orgId()));
        return new NotificationReadAllVO(result.getReadAt());
    }

    @PutMapping("/read-by-source")
    @Operation(summary = "按通知类型与业务来源将当前收件箱匹配未读通知标为已读")
    public NotificationReadBySourceVO readBySource(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext session,
            @Valid @RequestBody NotificationReadBySourceDTO dto) {
        var result = inboxNotificationService.markReadBySource(new NotificationReadBySourceParamsBO(
                session.userId(), session.orgId(), dto.getKind(), dto.getSourceId()));
        return new NotificationReadBySourceVO(result.getReadAt());
    }

    private NotificationVO toVO(NotificationResultBO notification) {
        var source = notification.getSource();
        NotificationSourceVO sourceVO = null;
        if (source != null) {
            var slot = source.getTaskSlot();
            sourceVO = new NotificationSourceVO(source.getProjectId(), source.getProjectTitle(), source.getItemId(),
                    source.getItemTitle(), slot == null ? null : new NotificationTaskSlotVO(slot.getName(),
                    slot.getSlotIndex(), slot.getSlotTotal(), slot.getSerialStep()), source.getApplicantName(),
                    source.getRequesterName(), source.getTargetType(), source.getTargetTitle(),
                    source.getTaskInstanceId(), source.getReviewComment());
        }
        return new NotificationVO(notification.getId(), notification.getKind().name(), notification.getSourceId(),
                notification.getCreatedAt(), notification.getReadAt(), sourceVO, notification.getThumbnailUrl(),
                notification.getLabel(), notification.getMessage(), notification.getTargetPath(),
                notification.getAvatarFallback());
    }
}
