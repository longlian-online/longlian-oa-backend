package online.longlian.app.controller.app;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.annotation.ResponseMessage;
import online.longlian.app.common.annotation.UserSession;
import online.longlian.app.common.enumeration.OrganizationDeclaration;
import online.longlian.app.common.security.CurrentUserContext;
import online.longlian.app.pojo.bo.auth.MfaStatusResultBO;
import online.longlian.app.pojo.bo.auth.MfaTotpInitResultBO;
import online.longlian.app.pojo.bo.auth.SessionLoginResultBO;
import online.longlian.app.pojo.dto.app.UserMfaTotpInitDTO;
import online.longlian.app.pojo.dto.common.MfaDisableDTO;
import online.longlian.app.pojo.dto.common.MfaRegenerateRecoveryCodesDTO;
import online.longlian.app.pojo.dto.common.MfaTotpConfirmDTO;
import online.longlian.app.pojo.vo.app.UserMfaDisableVO;
import online.longlian.app.pojo.vo.common.MfaRecoveryCodesVO;
import online.longlian.app.pojo.vo.common.MfaStatusVO;
import online.longlian.app.pojo.vo.common.MfaTotpInitVO;
import online.longlian.app.usecase.mfa.UserMfaUseCase;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "用户两步验证接口", description = "用户本人管理两步验证相关接口")
@RequestMapping("/app/user/mfa")
@RestController
@RequiredArgsConstructor
public class UserMfaController {

    private final UserMfaUseCase userMfaUseCase;
    private final CurrentUserContext currentUserContext;

    @Operation(summary = "查询本人两步验证状态")
    @GetMapping("/status")
    @UserSession(OrganizationDeclaration.NONE)
    @ResponseMessage("ok")
    public MfaStatusVO status() {
        MfaStatusResultBO bo = userMfaUseCase.getStatus(currentUserContext.requireUserId());
        return MfaStatusVO.builder()
                .enabled(bo.isEnabled())
                .enabledAt(bo.getEnabledAt())
                .methods(bo.getMethods())
                .remainingRecoveryCodes(bo.getRemainingRecoveryCodes())
                .build();
    }

    @Operation(summary = "初始化 TOTP 绑定")
    @PostMapping("/totp/init")
    @UserSession(OrganizationDeclaration.NONE)
    @ResponseMessage("初始化成功")
    public MfaTotpInitVO initTotp(@RequestBody @Valid UserMfaTotpInitDTO dto) {
        MfaTotpInitResultBO bo = userMfaUseCase.initTotpSetup(
                currentUserContext.requireUserId(),
                dto.getVerifyType(),
                dto.getPassword(),
                dto.getEmailCode()
        );
        return MfaTotpInitVO.builder()
                .setupToken(bo.getSetupToken())
                .otpauthUri(bo.getOtpauthUri())
                .manualSecret(bo.getManualSecret())
                .build();
    }

    @Operation(summary = "确认并开启 TOTP 两步验证")
    @PostMapping("/totp/confirm")
    @UserSession(OrganizationDeclaration.NONE)
    @ResponseMessage("两步验证已开启")
    public MfaRecoveryCodesVO confirmTotp(@RequestBody @Valid MfaTotpConfirmDTO dto) {
        List<String> codes = userMfaUseCase.confirmTotpSetup(
                currentUserContext.requireUserId(),
                dto.getSetupToken(),
                dto.getCode()
        );
        return MfaRecoveryCodesVO.builder().recoveryCodes(codes).build();
    }

    @Operation(summary = "重新生成一次性恢复码")
    @PostMapping("/recovery-codes/regenerate")
    @UserSession(OrganizationDeclaration.NONE)
    @ResponseMessage("恢复码已重新生成")
    public MfaRecoveryCodesVO regenerateRecoveryCodes(@RequestBody @Valid MfaRegenerateRecoveryCodesDTO dto) {
        List<String> codes = userMfaUseCase.regenerateRecoveryCodes(
                currentUserContext.requireUserId(),
                dto.getCode()
        );
        return MfaRecoveryCodesVO.builder().recoveryCodes(codes).build();
    }

    @Operation(summary = "关闭两步验证")
    @PostMapping("/disable")
    @UserSession(OrganizationDeclaration.NONE)
    @ResponseMessage("两步验证已关闭")
    public UserMfaDisableVO disable(@RequestBody @Valid MfaDisableDTO dto) {
        SessionLoginResultBO reissued = userMfaUseCase.disableMfa(
                currentUserContext.requireUserId(),
                dto.getPassword(),
                dto.getMethod(),
                dto.getCode()
        );
        return UserMfaDisableVO.builder()
                .token(reissued.getToken())
                .refreshToken(reissued.getRefreshToken())
                .build();
    }
}
