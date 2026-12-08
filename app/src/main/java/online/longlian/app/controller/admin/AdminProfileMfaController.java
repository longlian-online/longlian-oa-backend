package online.longlian.app.controller.admin;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.annotation.ResponseMessage;
import online.longlian.app.common.security.CurrentUserContext;
import online.longlian.app.pojo.bo.auth.MfaStatusResultBO;
import online.longlian.app.pojo.bo.auth.MfaTotpInitResultBO;
import online.longlian.app.pojo.dto.admin.AdminMfaTotpInitDTO;
import online.longlian.app.pojo.dto.common.MfaDisableDTO;
import online.longlian.app.pojo.dto.common.MfaRegenerateRecoveryCodesDTO;
import online.longlian.app.pojo.dto.common.MfaTotpConfirmDTO;
import online.longlian.app.pojo.vo.admin.AdminMfaDisableVO;
import online.longlian.app.pojo.vo.common.MfaRecoveryCodesVO;
import online.longlian.app.pojo.vo.common.MfaStatusVO;
import online.longlian.app.pojo.vo.common.MfaTotpInitVO;
import online.longlian.app.usecase.mfa.AdminMfaUseCase;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "管理员两步验证接口", description = "系统管理员本人管理两步验证相关接口")
@RequestMapping("/admin/profile/mfa")
@RestController
@RequiredArgsConstructor
public class AdminProfileMfaController {

    private final AdminMfaUseCase adminMfaUseCase;
    private final CurrentUserContext currentUserContext;

    @Operation(summary = "查询当前管理员两步验证状态")
    @GetMapping("/status")
    @ResponseMessage("ok")
    public MfaStatusVO status() {
        MfaStatusResultBO bo = adminMfaUseCase.getStatus(currentUserContext.getAdminId());
        return MfaStatusVO.builder()
                .enabled(bo.isEnabled())
                .enabledAt(bo.getEnabledAt())
                .methods(bo.getMethods())
                .remainingRecoveryCodes(bo.getRemainingRecoveryCodes())
                .build();
    }

    @Operation(summary = "初始化管理员 TOTP 绑定")
    @PostMapping("/totp/init")
    @ResponseMessage("初始化成功")
    public MfaTotpInitVO initTotp(@RequestBody @Valid AdminMfaTotpInitDTO dto) {
        MfaTotpInitResultBO bo = adminMfaUseCase.initTotpSetup(
                currentUserContext.getAdminId(),
                dto.getPassword()
        );
        return MfaTotpInitVO.builder()
                .setupToken(bo.getSetupToken())
                .otpauthUri(bo.getOtpauthUri())
                .manualSecret(bo.getManualSecret())
                .build();
    }

    @Operation(summary = "确认并开启管理员 TOTP 两步验证")
    @PostMapping("/totp/confirm")
    @ResponseMessage("两步验证已开启")
    public MfaRecoveryCodesVO confirmTotp(@RequestBody @Valid MfaTotpConfirmDTO dto) {
        List<String> codes = adminMfaUseCase.confirmTotpSetup(
                currentUserContext.getAdminId(),
                dto.getSetupToken(),
                dto.getCode()
        );
        return MfaRecoveryCodesVO.builder().recoveryCodes(codes).build();
    }

    @Operation(summary = "重新生成管理员一次性恢复码")
    @PostMapping("/recovery-codes/regenerate")
    @ResponseMessage("恢复码已重新生成")
    public MfaRecoveryCodesVO regenerateRecoveryCodes(@RequestBody @Valid MfaRegenerateRecoveryCodesDTO dto) {
        List<String> codes = adminMfaUseCase.regenerateRecoveryCodes(
                currentUserContext.getAdminId(),
                dto.getCode()
        );
        return MfaRecoveryCodesVO.builder().recoveryCodes(codes).build();
    }

    @Operation(summary = "关闭管理员两步验证")
    @PostMapping("/disable")
    @ResponseMessage("两步验证已关闭")
    public AdminMfaDisableVO disable(@RequestBody @Valid MfaDisableDTO dto) {
        String token = adminMfaUseCase.disableMfa(
                currentUserContext.getAdminId(),
                dto.getPassword(),
                dto.getMethod(),
                dto.getCode()
        );
        return AdminMfaDisableVO.builder().token(token).build();
    }
}
