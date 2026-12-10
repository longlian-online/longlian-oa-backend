package online.longlian.app.controller.admin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.annotation.ResponseMessage;
import online.longlian.app.common.security.CurrentUserContext;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.dto.admin.AdminMfaResetDTO;
import online.longlian.app.pojo.dto.admin.AdminUserListDTO;
import online.longlian.app.pojo.vo.admin.AdminUserSecurityVO;
import online.longlian.app.pojo.vo.common.PageResultVO;
import online.longlian.app.service.admin.account.AdminUserSecurityService;
import org.springframework.web.bind.annotation.*;

@Tag(name = "平台用户安全接口", description = "系统管理端查询用户基础账号安全状态与重置两步验证")
@RequestMapping("/admin/users")
@RestController
@RequiredArgsConstructor
public class AdminUserSecurityController {

    private final AdminUserSecurityService adminUserSecurityService;
    private final CurrentUserContext currentUserContext;

    @Operation(summary = "分页查询用户安全列表")
    @GetMapping("/")
    @ResponseMessage("ok")
    public PageResultVO<AdminUserSecurityVO> list(@Valid AdminUserListDTO dto) {
        PageResultBO<AdminUserSecurityVO> result = adminUserSecurityService.listUsers(
                dto.getKeyword(),
                new PageParamsBO(dto.getPageNum(), dto.getPageSize())
        );
        return new PageResultVO<>(result.getList(), result.getTotal());
    }

    @Operation(summary = "重置用户两步验证")
    @PostMapping("/{userId}/mfa/reset")
    @ResponseMessage("两步验证已重置")
    public void resetMfa(@PathVariable Long userId, @RequestBody @Valid AdminMfaResetDTO dto) {
        adminUserSecurityService.resetUserMfa(userId, currentUserContext.getAdminId(), dto.getReason());
    }
}
