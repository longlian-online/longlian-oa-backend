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
import online.longlian.app.pojo.dto.open.OpenFileCreateDTO;
import online.longlian.app.pojo.vo.open.OpenFileCreateVO;
import online.longlian.common.enumeration.IdempotencySource;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 开放面创建上传资源。用户与组织上下文全部来自密钥解出的 principal，不接受请求指定。
 * 返回类型为 Object：幂等回放时 data 是快照反序列化结果，不能再按 VO 强转。
 */
@RequiredArgsConstructor
@Tag(name = "开放接口-文件", description = "密钥认证的文件预签名直传与分块上传")
@SecurityRequirement(name = "XApiKey")
@RequestMapping("/open/v1/files")
@RestController
public class OpenFileController {

    private final OpenWriteCommandService openWriteCommandService;
    private final OpenFileService openFileService;

    @Operation(summary = "创建上传资源，返回预签名直传地址",
            description = "业务类型支持 task_submit（任务提交附件）、project_attachment（企划公共附件）、cover（企划封面）、thumbnail（企划缩略图）；"
                    + "大小上限与类型校验同站内；拿到 uploadUrl 后直接向存储服务 PUT 文件内容（不走密钥），"
                    + "完成后将 fileId 传给对应业务接口",
            parameters = @Parameter(name = "X-Idempotency-Key", in = ParameterIn.HEADER, required = true,
                    description = "调用方生成的幂等键（最长 64 字符），同键重发回放首次结果"))
    @ApiResponse(responseCode = "200", description = "成功，Result.data 为上传资源响应",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = OpenFileCreateVO.class)))
    @PostMapping
    public Object createUpload(HttpServletRequest request,
                               @AuthenticationPrincipal OpenApiPrincipal principal,
                               @Valid @RequestBody OpenFileCreateDTO dto) {
        IdempotencyCheckParamsBO checkParams =
                OpenIdempotencySupport.buildParams(request, IdempotencySource.OPEN_API, principal.keyId());
        return openWriteCommandService.execute(checkParams,
                () -> openFileService.createUpload(principal.userId(), principal.orgId(), dto));
    }
}
