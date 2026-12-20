package online.longlian.app.controller.open;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.common.util.OpenIdempotencySupport;
import online.longlian.app.infra.idempotency.OpenWriteCommandService;
import online.longlian.app.pojo.bo.notification.NotificationListParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationReadAllParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationReadParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationResultBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceResultBO;
import online.longlian.app.pojo.bo.notification.NotificationStatusParamsBO;
import online.longlian.app.pojo.bo.notification.NotificationTaskSlotBO;
import online.longlian.app.pojo.bo.open.IdempotencyCheckParamsBO;
import online.longlian.app.pojo.dto.open.OpenNotificationListDTO;
import online.longlian.app.pojo.vo.open.OpenNotificationPageVO;
import online.longlian.app.pojo.vo.open.OpenNotificationReadAllVO;
import online.longlian.app.pojo.vo.open.OpenNotificationReadVO;
import online.longlian.app.pojo.vo.open.OpenNotificationStatusVO;
import online.longlian.app.usecase.notification.InboxNotificationService;
import online.longlian.common.enumeration.IdempotencySource;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 开放面站内通知收件箱查询与已读标记。
 */
@Validated
@RequiredArgsConstructor
@Tag(name = "开放接口-站内通知", description = "密钥认证的个人收件箱未读状态、通知列表与已读操作")
@SecurityRequirement(name = "XApiKey")
@RequestMapping("/open/v1/notifications")
@RestController
public class OpenNotificationController {

    private final OpenWriteCommandService openWriteCommandService;
    private final InboxNotificationService inboxNotificationService;

    @Operation(summary = "检查当前收件箱是否有未读通知")
    @GetMapping("/status")
    public OpenNotificationStatusVO getStatus(@AuthenticationPrincipal OpenApiPrincipal principal) {
        var result = inboxNotificationService.getStatus(
                new NotificationStatusParamsBO(principal.userId(), principal.orgId()));
        return new OpenNotificationStatusVO(result.isHasUnread());
    }

    @Operation(summary = "按游标读取当前组织个人收件箱通知列表",
            description = "单页最多返回 20 条通知（未读优先、按创建时间降序）及当前未读总数；下一页将最后一条通知的 createdAt、id、readAt==null 传入游标参数")
    @GetMapping
    public OpenNotificationPageVO listNotifications(
            @AuthenticationPrincipal OpenApiPrincipal principal,
            @Valid OpenNotificationListDTO dto) {
        var result = inboxNotificationService.list(new NotificationListParamsBO(
                principal.userId(), principal.orgId(),
                dto.getBeforeCreatedAt(), dto.getBeforeId(), dto.getBeforeUnread()));
        return new OpenNotificationPageVO(
                result.getList().stream().map(this::toItemVO).toList(),
                result.isHasNext(),
                result.getUnreadCount());
    }

    @Operation(summary = "标记单条通知已读",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为已读时间",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = OpenNotificationReadVO.class)))
    @PutMapping("/{id}/read")
    public Object markRead(HttpServletRequest request,
                           @AuthenticationPrincipal OpenApiPrincipal principal,
                           @PathVariable @Positive Long id) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            var result = inboxNotificationService.markRead(
                    new NotificationReadParamsBO(principal.userId(), principal.orgId(), id));
            return new OpenNotificationReadVO(result.getId(), result.getReadAt());
        });
    }

    @Operation(summary = "将当前组织收件箱全部通知标记为已读",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为标记已读时间",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = OpenNotificationReadAllVO.class)))
    @PutMapping("/read-all")
    public Object markAllRead(HttpServletRequest request,
                              @AuthenticationPrincipal OpenApiPrincipal principal) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            var result = inboxNotificationService.markAllRead(
                    new NotificationReadAllParamsBO(principal.userId(), principal.orgId()));
            return new OpenNotificationReadAllVO(result.getReadAt());
        });
    }

    private OpenNotificationPageVO.NotificationItemVO toItemVO(NotificationResultBO bo) {
        NotificationSourceResultBO src = bo.getSource();
        OpenNotificationPageVO.SourceVO sourceVO = null;
        if (src != null) {
            NotificationTaskSlotBO slot = src.getTaskSlot();
            sourceVO = OpenNotificationPageVO.SourceVO.builder()
                    .projectId(src.getProjectId())
                    .projectTitle(src.getProjectTitle())
                    .itemId(src.getItemId())
                    .itemTitle(src.getItemTitle())
                    .taskInstanceId(src.getTaskInstanceId())
                    .taskSlot(slot == null ? null : new OpenNotificationPageVO.TaskSlotVO(
                            slot.getName(), slot.getSlotIndex(), slot.getSlotTotal(), slot.getSerialStep()))
                    .reviewComment(src.getReviewComment())
                    .applicantName(src.getApplicantName())
                    .requesterName(src.getRequesterName())
                    .targetType(src.getTargetType())
                    .targetTitle(src.getTargetTitle())
                    .build();
        }
        return OpenNotificationPageVO.NotificationItemVO.builder()
                .id(bo.getId())
                .kind(bo.getKind() == null ? null : bo.getKind().name())
                .sourceId(bo.getSourceId())
                .label(bo.getLabel())
                .message(bo.getMessage())
                .createdAt(bo.getCreatedAt())
                .readAt(bo.getReadAt())
                .source(sourceVO)
                .build();
    }
}
