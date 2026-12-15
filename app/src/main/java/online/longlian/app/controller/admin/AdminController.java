package online.longlian.app.controller.admin;

import org.springframework.security.access.prepost.PreAuthorize;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import online.longlian.app.common.annotation.ResponseMessage;
import online.longlian.app.common.security.CurrentUserContext;
import online.longlian.app.pojo.bo.admin.AdminCreateParamsBO;
import online.longlian.app.pojo.bo.admin.AdminListParamsBO;
import online.longlian.app.pojo.bo.admin.AdminListResultBO;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.dto.admin.AdminCreateDTO;
import online.longlian.app.pojo.dto.admin.AdminListDTO;
import online.longlian.app.pojo.dto.admin.AdminMfaResetDTO;
import online.longlian.app.pojo.vo.admin.AdminVO;
import online.longlian.app.pojo.vo.common.PageResultVO;
import online.longlian.app.service.admin.account.AdminManagementService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@Tag(name = "管理员接口", description = "管理员相关接口")
@RequestMapping("/admin/admins")
@RestController
@RequiredArgsConstructor
public class AdminController {

    private final AdminManagementService adminManagementService;
    private final CurrentUserContext currentUserContext;

    @Operation(summary = "创建管理员")
    @PreAuthorize("hasRole('root')")
    @PostMapping("/")
    @ResponseMessage("创建成功")
    public String create(@RequestBody @Valid AdminCreateDTO dto) {
        Long adminId = adminManagementService.create(
                AdminCreateParamsBO.builder()
                        .username(dto.getUsername())
                        .password(dto.getPassword())
                        .build(),
                currentUserContext.getAdminId()
        );
        return String.valueOf(adminId);
    }

    @Operation(summary = "删除管理员")
    @PreAuthorize("hasRole('root')")
    @DeleteMapping("/{id}")
    @ResponseMessage("删除成功")
    public void delete(@PathVariable Long id) {
        adminManagementService.delete(id, currentUserContext.getAdminId());
    }

    @Operation(summary = "重置管理员两步验证")
    @PreAuthorize("hasRole('root')")
    @PostMapping("/{id}/mfa/reset")
    @ResponseMessage("两步验证已重置")
    public void resetMfa(@PathVariable Long id, @RequestBody @Valid AdminMfaResetDTO dto) {
        adminManagementService.resetMfa(id, currentUserContext.getAdminId(), dto.getReason());
    }

    @Operation(summary = "分页查询管理员列表")
    @GetMapping("/")
    @ResponseMessage("ok")
    public PageResultVO<AdminVO> list(@Valid AdminListDTO dto) {
        AdminListParamsBO bo = AdminListParamsBO.builder()
                .page(new PageParamsBO(dto.getPageNum(), dto.getPageSize()))
                .build();

        PageResultBO<AdminListResultBO> adminPage = adminManagementService.list(bo);

        List<AdminVO> list = adminPage
                .getList()
                .stream()
                .map(admin -> new AdminVO(
                        admin.getId(),
                        admin.getUsername(),
                        admin.getRole(),
                        admin.getLastLoginAt(),
                        admin.getCreatedAt(),
                        admin.isMfaEnabled())
                )
                .toList();

        return new PageResultVO<>(list, adminPage.getTotal());
    }
}
