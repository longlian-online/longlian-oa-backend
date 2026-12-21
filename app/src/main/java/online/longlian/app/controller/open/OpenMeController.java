package online.longlian.app.controller.open;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.security.OpenApiPrincipal;
import online.longlian.app.pojo.vo.open.OpenMeVO;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 开放面身份自省接口。返回当前密钥绑定的用户、组织与密钥元信息。
 */
@RequiredArgsConstructor
@Tag(name = "开放接口-身份自省", description = "验证密钥有效性并查询绑定的用户与组织信息")
@SecurityRequirement(name = "XApiKey")
@RequestMapping("/open/v1/me")
@RestController
public class OpenMeController {

    private final OpenMeService openMeService;

    @Operation(summary = "查询当前密钥身份信息",
            description = "返回当前 X-Api-Key 绑定的用户、组织、密钥基本信息以及是否具备企划代管权限（hasPlanningOverride），可用于连通性与权限自检")
    @GetMapping
    public OpenMeVO getMe(@AuthenticationPrincipal OpenApiPrincipal principal) {
        return openMeService.getMe(principal);
    }
}
