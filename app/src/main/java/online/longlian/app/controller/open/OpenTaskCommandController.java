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
import online.longlian.app.pojo.dto.open.OpenTaskAbandonDTO;
import online.longlian.app.pojo.dto.open.OpenTaskSubmitDTO;
import online.longlian.app.pojo.vo.open.OpenTaskClaimVO;
import online.longlian.app.pojo.vo.open.OpenTaskSubmitVO;
import online.longlian.common.enumeration.IdempotencySource;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 开放面任务流转（接取/放弃/提交）。用户与组织上下文全部来自密钥解出的 principal，不接受请求指定。
 * 返回类型为 Object：幂等回放时 data 是快照反序列化结果，不能再按 VO 强转。
 */
@RequiredArgsConstructor
@Tag(name = "开放接口-任务流转", description = "密钥认证的任务接取、放弃与提交")
@SecurityRequirement(name = "XApiKey")
@RequestMapping("/open/v1/tasks/{instanceId}")
@RestController
public class OpenTaskCommandController {

    private final OpenWriteCommandService openWriteCommandService;
    private final OpenTaskCommandService openTaskCommandService;

    @Operation(summary = "接取任务",
            description = "状态机、revision 乐观锁与自动入组规则同站内；响应只含自动入组标记，"
                    + "同幂等键重发回放首次结果，任务归属不变",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为接取结果",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = OpenTaskClaimVO.class)))
    @PostMapping("/claim")
    public Object claimTask(HttpServletRequest request,
                            @AuthenticationPrincipal OpenApiPrincipal principal,
                            @PathVariable Long instanceId) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams,
                () -> openTaskCommandService.claimTask(instanceId, principal.userId(), principal.orgId()));
    }

    @Operation(summary = "放弃任务",
            description = "须匹配当前 revision（expectedRevision）；仅当前接取人本人或企划当前负责人本人可放弃（管理身份不放大权限），"
                    + "成功无业务数据，同幂等键重发不重复执行",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为 null")
    @PostMapping("/abandon")
    public Object abandonTask(HttpServletRequest request,
                              @AuthenticationPrincipal OpenApiPrincipal principal,
                              @PathVariable Long instanceId,
                              @Valid @RequestBody OpenTaskAbandonDTO dto) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams, () -> {
            openTaskCommandService.abandonTask(
                    instanceId, principal.userId(), principal.orgId(), dto.getExpectedRevision());
            return null;
        });
    }

    @Operation(summary = "提交任务",
            description = "values 键名必须来自 GET /open/v1/items/{itemId}/flow 对应节点的 submitFields[].key，未定义键会被拒绝；"
                    + "text/textarea/select 传字符串，number 传十进制数字字符串，file 传 {\"fileId\":\"<正整数字符串>\"}（由 POST /open/v1/files 上传 task_submit 获得）；"
                    + "可选 handoverNote 留给下一阶段执行人；提交规则同站内，响应只含本次提交版本号，同幂等键重发回放首次结果、提交版本数不涨",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为提交版本号",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = OpenTaskSubmitVO.class)))
    @PostMapping("/submit")
    public Object submitTask(HttpServletRequest request,
                             @AuthenticationPrincipal OpenApiPrincipal principal,
                             @PathVariable Long instanceId,
                             @Valid @RequestBody OpenTaskSubmitDTO dto) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams,
                () -> openTaskCommandService.submitTask(
                        instanceId, principal.userId(), principal.orgId(), dto.getValues(), dto.getHandoverNote()));
    }
}
