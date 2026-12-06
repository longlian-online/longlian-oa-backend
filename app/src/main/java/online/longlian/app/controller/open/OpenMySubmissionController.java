package online.longlian.app.controller.open;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.pojo.dto.open.OpenMySubmissionListDTO;
import online.longlian.app.pojo.vo.open.OpenMySubmissionVO;
import online.longlian.app.pojo.vo.open.OpenPageVO;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 开放面我的提交历史查询。组织上下文全部来自密钥解出的 principal，不接受请求指定。
 */
@RequiredArgsConstructor
@Tag(name = "开放接口-我的提交历史", description = "密钥用户在密钥组织内提交过的任务聚合列表")
@SecurityRequirement(name = "XApiKey")
@RequestMapping("/open/v1/my-submissions")
@RestController
public class OpenMySubmissionController {

    private final OpenMySubmissionService openMySubmissionService;

    @Operation(summary = "我的提交历史",
            description = "按任务实例聚合当前用户在密钥组织内提交过的任务，按最近提交时间升序键集翻页；"
                    + "支持 keyword 搜索与 updatedSince 增量拉取；详细版本内容走 /open/v1/tasks/{id}/submissions")
    @GetMapping
    public OpenPageVO<OpenMySubmissionVO> listMySubmissions(
            @AuthenticationPrincipal OpenApiPrincipal principal,
            @Valid OpenMySubmissionListDTO dto) {
        return openMySubmissionService.listMySubmissions(principal.userId(), principal.orgId(), dto);
    }
}
