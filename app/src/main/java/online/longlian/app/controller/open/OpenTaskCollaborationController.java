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
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.common.util.OpenIdempotencySupport;
import online.longlian.app.infra.idempotency.OpenWriteCommandService;
import online.longlian.app.pojo.bo.open.IdempotencyCheckParamsBO;
import online.longlian.app.pojo.dto.open.OpenTaskAssignDTO;
import online.longlian.app.pojo.dto.open.OpenTaskProxySubmitDTO;
import online.longlian.app.pojo.dto.open.OpenTaskRejectDTO;
import online.longlian.app.pojo.dto.open.OpenTaskResetDTO;
import online.longlian.app.pojo.dto.open.OpenTaskSubmitDTO;
import online.longlian.app.pojo.vo.open.OpenTaskClaimVO;
import online.longlian.app.pojo.vo.open.OpenTaskDraftVO;
import online.longlian.app.pojo.vo.open.OpenTaskHandoverNoteVO;
import online.longlian.app.pojo.vo.open.OpenTaskSubmitVO;
import online.longlian.common.enumeration.IdempotencySource;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 开放面任务上下游协作、质检打回、调度与暂存接口。
 */
@RequiredArgsConstructor
@Tag(name = "开放接口-任务协作与暂存", description = "密钥认证的交接备注、打回、重置、负责人分配/代提交与暂存管理")
@SecurityRequirement(name = "XApiKey")
@RequestMapping("/open/v1/tasks/{instanceId}")
@RestController
public class OpenTaskCollaborationController {

    private final OpenWriteCommandService openWriteCommandService;
    private final OpenTaskCommandService openTaskCommandService;
    private final OpenTaskQueryService openTaskQueryService;

    @Operation(summary = "查询上一阶段交接备注列表",
            description = "返回紧邻上一阶段最新有效提交留下的非空交接备注，按节点顺序排列")
    @GetMapping("/handover-notes")
    public List<OpenTaskHandoverNoteVO> listHandoverNotes(
            @AuthenticationPrincipal OpenApiPrincipal principal,
            @PathVariable Long instanceId) {
        return openTaskQueryService.listHandoverNotes(instanceId, principal.userId(), principal.orgId());
    }

    @Operation(summary = "打回已完成任务",
            description = "仅紧邻下一阶段已接取执行人或企划当前负责人本人可将已完成且后续阶段无完成任务的节点打回至 CLAIMED（管理身份不放大权限）；"
                    + "保留原接取人并同步重开已完成项目、发送打回通知",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为 null")
    @PostMapping("/reject")
    public Object rejectTask(HttpServletRequest request,
                             @AuthenticationPrincipal OpenApiPrincipal principal,
                             @PathVariable Long instanceId,
                             @Valid @RequestBody OpenTaskRejectDTO dto) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            openTaskCommandService.rejectTask(
                    instanceId, principal.userId(), principal.orgId(),
                    dto.getExpectedRevision(), dto.getReviewComment());
            return null;
        });
    }

    @Operation(summary = "接取人重置已提交任务",
            description = "当前任务接取人本人将 COMPLETED 任务撤回至 CLAIMED 以重新提交（请求体可省略或传入 expectedRevision 乐观锁）；若项目已完成同步重开",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为 null")
    @PostMapping("/reset")
    public Object resetTask(HttpServletRequest request,
                            @AuthenticationPrincipal OpenApiPrincipal principal,
                            @PathVariable Long instanceId,
                            @Valid @RequestBody(required = false) OpenTaskResetDTO dto) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            Long expectedRevision = dto == null ? null : dto.getExpectedRevision();
            openTaskCommandService.resetTask(instanceId, principal.userId(), principal.orgId(), expectedRevision);
            return null;
        });
    }

    @Operation(summary = "分配未接取任务",
            description = "仅企划当前负责人本人可将 PENDING 任务直接分配给本组织启用组员（管理身份不放大权限）；"
                    + "目标组员未在企划工坊时自动加入并发送通知",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为自动入组标记",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = OpenTaskClaimVO.class)))
    @PostMapping("/assign")
    public Object assignTask(HttpServletRequest request,
                             @AuthenticationPrincipal OpenApiPrincipal principal,
                             @PathVariable Long instanceId,
                             @Valid @RequestBody OpenTaskAssignDTO dto) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams,
                () -> openTaskCommandService.assignTask(
                        instanceId, principal.userId(), principal.orgId(),
                        dto.getAssigneeId(), dto.getExpectedRevision()));
    }

    @Operation(summary = "代提交未接取任务",
            description = "仅企划当前负责人本人可将前置阶段已全部完成的 PENDING 任务按指定时间记在目标启用组员名下完成（管理身份不放大权限），返回提交版本号",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为提交版本号",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = OpenTaskSubmitVO.class)))
    @PostMapping("/proxy-submit")
    public Object proxySubmitTask(HttpServletRequest request,
                                  @AuthenticationPrincipal OpenApiPrincipal principal,
                                  @PathVariable Long instanceId,
                                  @Valid @RequestBody OpenTaskProxySubmitDTO dto) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams,
                () -> openTaskCommandService.proxySubmitTask(
                        instanceId, principal.userId(), principal.orgId(),
                        dto.getAssigneeId(), dto.getSubmittedAt(), dto.getExpectedRevision(),
                        dto.getValues(), dto.getHandoverNote()));
    }

    @Operation(summary = "读取当前接取人任务暂存",
            description = "仅当前任务接取人本人可读取暂存的表单值与交接备注；未暂存时返回空对象")
    @GetMapping("/draft")
    public OpenTaskDraftVO getTaskDraft(
            @AuthenticationPrincipal OpenApiPrincipal principal,
            @PathVariable Long instanceId) {
        return openTaskQueryService.getTaskDraft(instanceId, principal.userId(), principal.orgId());
    }

    @Operation(summary = "保存任务暂存",
            description = "仅当前任务接取人本人可覆盖保存暂存表单值与交接备注，不改变任务状态与提交计数",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为 null")
    @PutMapping("/draft")
    public Object saveTaskDraft(HttpServletRequest request,
                                @AuthenticationPrincipal OpenApiPrincipal principal,
                                @PathVariable Long instanceId,
                                @Valid @RequestBody OpenTaskSubmitDTO dto) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            openTaskCommandService.saveTaskDraft(
                    instanceId, principal.userId(), principal.orgId(),
                    dto.getValues(), dto.getHandoverNote());
            return null;
        });
    }

    @Operation(summary = "将任务暂存转为正式提交",
            description = "仅当前任务接取人本人可将已保存的暂存转为正式提交并清空暂存，返回本次提交版本号",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为提交版本号",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = OpenTaskSubmitVO.class)))
    @PostMapping("/draft/submit")
    public Object submitTaskDraft(HttpServletRequest request,
                                  @AuthenticationPrincipal OpenApiPrincipal principal,
                                  @PathVariable Long instanceId) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams,
                () -> openTaskCommandService.submitTaskDraft(
                        instanceId, principal.userId(), principal.orgId()));
    }
}
