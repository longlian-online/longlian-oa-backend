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
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.common.util.OpenIdempotencySupport;
import online.longlian.app.infra.idempotency.OpenWriteCommandService;
import online.longlian.app.pojo.bo.open.IdempotencyCheckParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemCompleteParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemDeleteParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemOrderQueryParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemReorderParamsBO;
import online.longlian.app.pojo.bo.workflow.item.ItemUpdateParamsBO;
import online.longlian.app.pojo.dto.open.OpenDeletionReasonDTO;
import online.longlian.app.pojo.dto.open.OpenProjectItemReorderDTO;
import online.longlian.app.pojo.dto.open.OpenProjectItemUpdateDTO;
import online.longlian.app.pojo.vo.open.OpenProjectItemOrderEntryVO;
import online.longlian.app.service.workflow.item.ItemService;
import online.longlian.app.usecase.deletion.DeletionRequestService;
import online.longlian.common.enumeration.IdempotencySource;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 开放面项目生命周期与排序管理：修改项目标题、标记完成、删除/删除申请、查询与保存排序。
 * 所有操作允许企划当前负责人或具备企划代管权限（org:planning-override）的成员执行（allowAdminOverride = true）。
 */
@RequiredArgsConstructor
@Tag(name = "开放接口-项目生命周期", description = "密钥认证的项目标题修改、标记完成、删除与自定义排序")
@SecurityRequirement(name = "XApiKey")
@RequestMapping("/open/v1/projects/{projectId}/items")
@RestController
public class OpenProjectItemLifecycleController {

    private final OpenWriteCommandService openWriteCommandService;
    private final ItemService itemService;
    private final DeletionRequestService deletionRequestService;

    @Operation(summary = "修改项目标题",
            description = "企划当前负责人或具备企划代管权限的成员可修改项目标题；同步更新该项目待审删除申请的标题快照",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为 null")
    @PutMapping("/{itemId}")
    public Object updateProjectItem(HttpServletRequest request,
                                    @AuthenticationPrincipal OpenApiPrincipal principal,
                                    @PathVariable Long projectId,
                                    @PathVariable Long itemId,
                                    @Valid @RequestBody OpenProjectItemUpdateDTO dto) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            itemService.updateProjectItem(ItemUpdateParamsBO.builder()
                    .projectId(projectId)
                    .itemId(itemId)
                    .orgId(principal.orgId())
                    .userId(principal.userId())
                    .allowAdminOverride(true)
                    .title(dto.getTitle())
                    .build());
            return null;
        });
    }

    @Operation(summary = "完成项目",
            description = "企划当前负责人或具备企划代管权限的成员可将全部任务节点均已完成的项目标记为 COMPLETED 并记录完成时间；已完成时再次调用幂等返回",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为 null")
    @PostMapping("/{itemId}/complete")
    public Object completeProjectItem(HttpServletRequest request,
                                      @AuthenticationPrincipal OpenApiPrincipal principal,
                                      @PathVariable Long projectId,
                                      @PathVariable Long itemId) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            itemService.completeProjectItem(ItemCompleteParamsBO.builder()
                    .projectId(projectId)
                    .itemId(itemId)
                    .orgId(principal.orgId())
                    .userId(principal.userId())
                    .allowAdminOverride(true)
                    .build());
            return null;
        });
    }

    @Operation(summary = "删除项目",
            description = "企划当前负责人或具备企划代管权限的成员可删除从未产生过提交记录的项目；存在过提交记录（含已打回/已重置）时请改调提交删除申请接口",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为 null")
    @DeleteMapping("/{itemId}")
    public Object deleteProjectItem(HttpServletRequest request,
                                    @AuthenticationPrincipal OpenApiPrincipal principal,
                                    @PathVariable Long projectId,
                                    @PathVariable Long itemId) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            itemService.deleteProjectItem(ItemDeleteParamsBO.builder()
                    .projectId(projectId)
                    .itemId(itemId)
                    .orgId(principal.orgId())
                    .userId(principal.userId())
                    .allowAdminOverride(true)
                    .build());
            return null;
        });
    }

    @Operation(summary = "提交项目删除申请",
            description = "项目存在过提交记录（含已打回/已重置）时，由企划当前负责人或具备企划代管权限的成员提交删除申请，待组织审核通过后删除",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为 null")
    @PostMapping("/{itemId}/deletion-requests")
    public Object createItemDeletionRequest(HttpServletRequest request,
                                            @AuthenticationPrincipal OpenApiPrincipal principal,
                                            @PathVariable Long projectId,
                                            @PathVariable Long itemId,
                                            @Valid @RequestBody OpenDeletionReasonDTO dto) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            deletionRequestService.createItemRequest(
                    projectId, itemId, principal.userId(), principal.orgId(), dto.getReason(), true);
            return null;
        });
    }

    @Operation(summary = "查询企划内全部项目当前自定义顺序",
            description = "企划当前负责人或具备企划代管权限的成员可读取，按自定义排序返回全部项目 ID 与标题（不受状态筛选和分页限制），供重排前读取 expectedItemIds")
    @GetMapping("/order")
    public List<OpenProjectItemOrderEntryVO> getProjectItemOrder(
            @AuthenticationPrincipal OpenApiPrincipal principal,
            @PathVariable Long projectId) {
        return itemService.getProjectItemOrder(ItemOrderQueryParamsBO.builder()
                        .projectId(projectId)
                        .orgId(principal.orgId())
                        .operatorId(principal.userId())
                        .allowAdminOverride(true)
                        .build())
                .stream()
                .map(entry -> new OpenProjectItemOrderEntryVO(entry.getId(), entry.getTitle()))
                .toList();
    }

    @Operation(summary = "保存企划内全部项目顺序",
            description = "企划当前负责人或具备企划代管权限的成员可操作；expectedItemIds 与当前库内顺序不一致时按并发冲突拒绝覆盖",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为 null")
    @PutMapping("/order")
    public Object reorderProjectItems(HttpServletRequest request,
                                      @AuthenticationPrincipal OpenApiPrincipal principal,
                                      @PathVariable Long projectId,
                                      @Valid @RequestBody OpenProjectItemReorderDTO dto) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            itemService.reorderProjectItems(ItemReorderParamsBO.builder()
                    .projectId(projectId)
                    .orgId(principal.orgId())
                    .operatorId(principal.userId())
                    .allowAdminOverride(true)
                    .expectedItemIds(dto.getExpectedItemIds())
                    .itemIds(dto.getItemIds())
                    .build());
            return null;
        });
    }
}
