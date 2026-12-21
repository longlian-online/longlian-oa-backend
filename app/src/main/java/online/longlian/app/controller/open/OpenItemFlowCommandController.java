package online.longlian.app.controller.open;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.common.util.OpenIdempotencySupport;
import online.longlian.app.infra.idempotency.OpenWriteCommandService;
import online.longlian.app.pojo.bo.open.IdempotencyCheckParamsBO;
import online.longlian.app.pojo.bo.workflow.flow.ItemTaskFlowUpdateParamsBO;
import online.longlian.app.pojo.dto.open.OpenItemFlowUpdateDTO;
import online.longlian.app.service.workflow.flow.ItemTaskFlowService;
import online.longlian.common.enumeration.IdempotencySource;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 开放面项目任务流动态编辑。企划当前负责人或具备企划代管权限（org:planning-override）的成员可操作（allowAdminOverride = true）。
 */
@RequiredArgsConstructor
@Tag(name = "开放接口-任务流", description = "密钥认证的项目任务流查询与编辑")
@SecurityRequirement(name = "XApiKey")
@RequestMapping("/open/v1/items")
@RestController
public class OpenItemFlowCommandController {

    private final OpenWriteCommandService openWriteCommandService;
    private final ItemTaskFlowService itemTaskFlowService;

    @Operation(summary = "编辑项目任务流",
            description = "企划当前负责人或具备企划代管权限的成员可操作；可新增启用中的原子任务、移除未接取且无提交记录的节点、改名及调整阶段与并行顺序；"
                    + "已有节点的 revision 必须与当前任务一致，否则整次拒绝",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为 null")
    @PutMapping("/{itemId}/flow")
    public Object updateItemTaskFlow(HttpServletRequest request,
                                     @AuthenticationPrincipal OpenApiPrincipal principal,
                                     @PathVariable Long itemId,
                                     @Valid @RequestBody OpenItemFlowUpdateDTO dto) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            List<ItemTaskFlowUpdateParamsBO.TaskFlowNodeParamsBO> nodes = dto.getNodes().stream()
                    .map(node -> {
                        if (node.getNodeId() != null && node.getRevision() == null) {
                            throw new AppException(ResultCode.PARAM_ERROR, "已有节点的任务修订号不能为空");
                        }
                        return ItemTaskFlowUpdateParamsBO.TaskFlowNodeParamsBO.builder()
                                .id(node.getNodeId())
                                .baseTaskId(node.getBaseTaskId())
                                .sort(node.getSort())
                                .parallelSort(node.getParallelSort())
                                .name(node.getName())
                                .revision(node.getNodeId() == null ? null : node.getRevision())
                                .build();
                    })
                    .toList();
            List<ItemTaskFlowUpdateParamsBO.TaskFlowNodeDeleteParamsBO> removed = dto.getRemoved() == null
                    ? List.of()
                    : dto.getRemoved().stream()
                    .map(item -> ItemTaskFlowUpdateParamsBO.TaskFlowNodeDeleteParamsBO.builder()
                            .id(item.getNodeId())
                            .revision(item.getRevision())
                            .build())
                    .toList();
            itemTaskFlowService.updateItemTaskFlow(ItemTaskFlowUpdateParamsBO.builder()
                    .itemId(itemId)
                    .orgId(principal.orgId())
                    .operatorId(principal.userId())
                    .allowAdminOverride(true)
                    .nodes(nodes)
                    .removed(removed)
                    .build());
            return null;
        });
    }
}
