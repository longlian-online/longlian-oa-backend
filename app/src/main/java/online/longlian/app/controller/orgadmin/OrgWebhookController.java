package online.longlian.app.controller.orgadmin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.annotation.ResponseMessage;
import online.longlian.app.common.annotation.UserSession;
import online.longlian.app.common.enumeration.OrganizationDeclaration;
import online.longlian.app.common.resolver.SessionContext;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.webhook.WebhookCreateParamsBO;
import online.longlian.app.pojo.bo.webhook.WebhookDeliveryListParamsBO;
import online.longlian.app.pojo.bo.webhook.WebhookDeliveryResultBO;
import online.longlian.app.pojo.bo.webhook.WebhookEndpointResultBO;
import online.longlian.app.pojo.bo.webhook.WebhookSecretResultBO;
import online.longlian.app.pojo.bo.webhook.WebhookTestResultBO;
import online.longlian.app.pojo.bo.webhook.WebhookUpdateParamsBO;
import online.longlian.app.pojo.dto.orgadmin.OrgWebhookCreateDTO;
import online.longlian.app.pojo.dto.orgadmin.OrgWebhookDeliveryListDTO;
import online.longlian.app.pojo.dto.orgadmin.OrgWebhookUpdateDTO;
import online.longlian.app.pojo.vo.common.PageResultVO;
import online.longlian.app.pojo.vo.orgadmin.OrgWebhookDeliveryVO;
import online.longlian.app.pojo.vo.orgadmin.OrgWebhookEndpointVO;
import online.longlian.app.pojo.vo.orgadmin.OrgWebhookSecretVO;
import online.longlian.app.pojo.vo.orgadmin.OrgWebhookTestResultVO;
import online.longlian.app.service.webhook.OrgWebhookService;
import online.longlian.app.common.annotation.RequireOrgPermission;
import online.longlian.app.common.enumeration.OrgPermission;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "组织 Webhook", description = "组织级 Webhook 订阅端点、投递日志与重放管理")
@RequestMapping("/orgadmin/webhooks")
@RestController
@RequiredArgsConstructor
@RequireOrgPermission(OrgPermission.WEBHOOKS)
public class OrgWebhookController {

    private final OrgWebhookService webhookService;

    @Operation(summary = "查询本组织 Webhook 端点列表")
    @GetMapping("")
    @ResponseMessage("查询成功")
    public List<OrgWebhookEndpointVO> listEndpoints(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext) {
        return webhookService.listEndpoints(sessionContext.orgId()).stream()
                .map(OrgWebhookController::toEndpointVO)
                .toList();
    }

    @Operation(summary = "创建 Webhook 端点（一次性返回签名密钥）")
    @PostMapping("")
    @ResponseMessage("创建成功")
    public OrgWebhookSecretVO createEndpoint(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @RequestBody @Valid OrgWebhookCreateDTO dto) {
        WebhookSecretResultBO result = webhookService.createEndpoint(WebhookCreateParamsBO.builder()
                .orgId(sessionContext.orgId())
                .creatorId(sessionContext.userId())
                .name(dto.getName())
                .url(dto.getUrl())
                .allowHttp(dto.getAllowHttp())
                .events(dto.getEvents())
                .build());
        return new OrgWebhookSecretVO(result.id(), result.secret());
    }

    @Operation(summary = "编辑 Webhook 端点")
    @PutMapping("/{endpointId}")
    @ResponseMessage("修改成功")
    public void updateEndpoint(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long endpointId,
            @RequestBody @Valid OrgWebhookUpdateDTO dto) {
        webhookService.updateEndpoint(WebhookUpdateParamsBO.builder()
                .orgId(sessionContext.orgId())
                .endpointId(endpointId)
                .name(dto.getName())
                .url(dto.getUrl())
                .allowHttp(dto.getAllowHttp())
                .events(dto.getEvents())
                .enabled(dto.getEnabled())
                .build());
    }

    @Operation(summary = "轮换 Webhook 签名密钥")
    @PostMapping("/{endpointId}/rotate-secret")
    @ResponseMessage("轮换成功")
    public OrgWebhookSecretVO rotateSecret(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long endpointId) {
        WebhookSecretResultBO result = webhookService.rotateSecret(sessionContext.orgId(), endpointId);
        return new OrgWebhookSecretVO(result.id(), result.secret());
    }

    @Operation(summary = "删除 Webhook 端点")
    @DeleteMapping("/{endpointId}")
    @ResponseMessage("删除成功")
    public void deleteEndpoint(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long endpointId) {
        webhookService.deleteEndpoint(sessionContext.orgId(), endpointId);
    }

    @Operation(summary = "发送测试 Ping 事件")
    @PostMapping("/{endpointId}/test")
    @ResponseMessage("测试完成")
    public OrgWebhookTestResultVO testPing(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long endpointId) {
        WebhookTestResultBO result = webhookService.testPing(
                sessionContext.orgId(), endpointId, sessionContext.userId());
        return OrgWebhookTestResultVO.builder()
                .success(result.success())
                .httpStatus(result.httpStatus())
                .durationMs(result.durationMs())
                .responseSnippet(result.responseSnippet())
                .errorMessage(result.errorMessage())
                .build();
    }

    @Operation(summary = "分页查询端点投递日志")
    @GetMapping("/{endpointId}/deliveries")
    @ResponseMessage("查询成功")
    public PageResultVO<OrgWebhookDeliveryVO> listDeliveries(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long endpointId,
            @ModelAttribute @Valid OrgWebhookDeliveryListDTO dto) {
        PageResultBO<WebhookDeliveryResultBO> result = webhookService.listDeliveries(
                WebhookDeliveryListParamsBO.builder()
                        .orgId(sessionContext.orgId())
                        .endpointId(endpointId)
                        .status(dto.getStatus())
                        .eventType(dto.getEventType())
                        .page(new PageParamsBO(dto.getPageNum(), dto.getPageSize()))
                        .build());
        List<OrgWebhookDeliveryVO> list = result.getList().stream()
                .map(OrgWebhookController::toDeliveryVO)
                .toList();
        return new PageResultVO<>(list, result.getTotal());
    }

    @Operation(summary = "手动重放失败或跳过的投递记录")
    @PostMapping("/deliveries/{deliveryId}/replay")
    @ResponseMessage("已重新加入投递队列")
    public void replayDelivery(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long deliveryId) {
        webhookService.replayDelivery(sessionContext.orgId(), deliveryId);
    }

    private static OrgWebhookEndpointVO toEndpointVO(WebhookEndpointResultBO bo) {
        return OrgWebhookEndpointVO.builder()
                .id(bo.id())
                .name(bo.name())
                .url(bo.url())
                .allowHttp(bo.allowHttp())
                .events(bo.events())
                .status(bo.status())
                .consecutiveFailures(bo.consecutiveFailures())
                .firstFailureAt(bo.firstFailureAt())
                .lastDeliveredAt(bo.lastDeliveredAt())
                .lastStatusCode(bo.lastStatusCode())
                .createdAt(bo.createdAt())
                .updatedAt(bo.updatedAt())
                .build();
    }

    private static OrgWebhookDeliveryVO toDeliveryVO(WebhookDeliveryResultBO bo) {
        return OrgWebhookDeliveryVO.builder()
                .id(bo.id())
                .endpointId(bo.endpointId())
                .eventId(bo.eventId())
                .eventType(bo.eventType())
                .status(bo.status())
                .attemptCount(bo.attemptCount())
                .httpStatus(bo.httpStatus())
                .durationMs(bo.durationMs())
                .responseSnippet(bo.responseSnippet())
                .lastError(bo.lastError())
                .nextRetryAt(bo.nextRetryAt())
                .deliveredAt(bo.deliveredAt())
                .createdAt(bo.createdAt())
                .payload(bo.payload())
                .build();
    }
}
