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
import online.longlian.app.pojo.dto.orgadmin.OrgWebhookCreateDTO;
import online.longlian.app.pojo.dto.orgadmin.OrgWebhookDeliveryListDTO;
import online.longlian.app.pojo.dto.orgadmin.OrgWebhookUpdateDTO;
import online.longlian.app.pojo.vo.common.PageResultVO;
import online.longlian.app.pojo.vo.orgadmin.OrgWebhookDeliveryVO;
import online.longlian.app.pojo.vo.orgadmin.OrgWebhookEndpointVO;
import online.longlian.app.pojo.vo.orgadmin.OrgWebhookSecretVO;
import online.longlian.app.pojo.vo.orgadmin.OrgWebhookTestResultVO;
import online.longlian.app.usecase.webhook.OrgWebhookAdminService;
import org.springframework.security.access.prepost.PreAuthorize;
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
@PreAuthorize("hasRole('ORG_ADMIN')")
public class OrgWebhookController {

    private final OrgWebhookAdminService webhookAdminService;

    @Operation(summary = "查询本组织 Webhook 端点列表")
    @GetMapping("")
    @ResponseMessage("查询成功")
    public List<OrgWebhookEndpointVO> listEndpoints(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext) {
        return webhookAdminService.listEndpoints(sessionContext.orgId());
    }

    @Operation(summary = "创建 Webhook 端点（一次性返回签名密钥）")
    @PostMapping("")
    @ResponseMessage("创建成功")
    public OrgWebhookSecretVO createEndpoint(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @RequestBody @Valid OrgWebhookCreateDTO dto) {
        return webhookAdminService.createEndpoint(
                sessionContext.orgId(), sessionContext.userId(), dto.getName(), dto.getUrl(), dto.getEvents());
    }

    @Operation(summary = "编辑 Webhook 端点")
    @PutMapping("/{endpointId}")
    @ResponseMessage("修改成功")
    public void updateEndpoint(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long endpointId,
            @RequestBody @Valid OrgWebhookUpdateDTO dto) {
        webhookAdminService.updateEndpoint(
                sessionContext.orgId(), endpointId, dto.getName(), dto.getUrl(), dto.getEvents(), dto.getEnabled());
    }

    @Operation(summary = "轮换 Webhook 签名密钥")
    @PostMapping("/{endpointId}/rotate-secret")
    @ResponseMessage("轮换成功")
    public OrgWebhookSecretVO rotateSecret(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long endpointId) {
        return webhookAdminService.rotateSecret(sessionContext.orgId(), endpointId);
    }

    @Operation(summary = "删除 Webhook 端点")
    @DeleteMapping("/{endpointId}")
    @ResponseMessage("删除成功")
    public void deleteEndpoint(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long endpointId) {
        webhookAdminService.deleteEndpoint(sessionContext.orgId(), endpointId);
    }

    @Operation(summary = "发送测试 Ping 事件")
    @PostMapping("/{endpointId}/test")
    @ResponseMessage("测试完成")
    public OrgWebhookTestResultVO testPing(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long endpointId) {
        return webhookAdminService.testPing(sessionContext.orgId(), endpointId, sessionContext.userId());
    }

    @Operation(summary = "分页查询端点投递日志")
    @GetMapping("/{endpointId}/deliveries")
    @ResponseMessage("查询成功")
    public PageResultVO<OrgWebhookDeliveryVO> listDeliveries(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long endpointId,
            @ModelAttribute @Valid OrgWebhookDeliveryListDTO dto) {
        PageResultBO<OrgWebhookDeliveryVO> result = webhookAdminService.listDeliveries(
                sessionContext.orgId(), endpointId, dto.getStatus(), dto.getEventType(),
                new PageParamsBO(dto.getPageNum(), dto.getPageSize()));
        return new PageResultVO<>(result.getList(), result.getTotal());
    }

    @Operation(summary = "手动重放失败或跳过的投递记录")
    @PostMapping("/deliveries/{deliveryId}/replay")
    @ResponseMessage("已重新加入投递队列")
    public void replayDelivery(
            @UserSession(OrganizationDeclaration.REQUIRED) SessionContext sessionContext,
            @PathVariable Long deliveryId) {
        webhookAdminService.replayDelivery(sessionContext.orgId(), deliveryId);
    }
}
