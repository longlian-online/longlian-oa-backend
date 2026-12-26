package online.longlian.app.usecase.mfa;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.enumeration.MfaSubjectType;
import online.longlian.app.common.enumeration.MfaVerifyMethod;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.AdminMapper;
import online.longlian.app.pojo.bo.auth.MfaStatusResultBO;
import online.longlian.app.pojo.bo.auth.MfaTotpInitResultBO;
import online.longlian.app.pojo.entity.Admin;
import online.longlian.app.service.auth.admin.AdminSessionService;
import online.longlian.app.service.auth.mfa.MfaService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 系统管理端本人两步验证编排用例。
 */
@Service
@RequiredArgsConstructor
public class AdminMfaUseCase {

    private final AdminMapper adminMapper;
    private final PasswordEncoder passwordEncoder;
    private final MfaService mfaService;
    private final AdminSessionService adminSessionService;

    public MfaStatusResultBO getStatus(Long adminId) {
        return mfaService.getStatus(MfaSubjectType.ADMIN, adminId);
    }

    public MfaTotpInitResultBO initTotpSetup(Long adminId, String password) {
        Admin admin = requireAdmin(adminId);
        if (!passwordEncoder.matches(password, admin.getPassword())) {
            throw new AppException(ResultCode.OPERATION_FAIL, "当前密码错误");
        }
        return mfaService.initTotpSetup(MfaSubjectType.ADMIN, adminId, admin.getUsername());
    }

    public List<String> confirmTotpSetup(Long adminId, String setupToken, String code) {
        requireAdmin(adminId);
        return mfaService.confirmTotpSetup(MfaSubjectType.ADMIN, adminId, setupToken, code);
    }

    public List<String> regenerateRecoveryCodes(Long adminId, String totpCode) {
        requireAdmin(adminId);
        return mfaService.regenerateRecoveryCodes(MfaSubjectType.ADMIN, adminId, totpCode);
    }

    @Transactional(rollbackFor = Exception.class)
    public String disableMfa(Long adminId, String password, MfaVerifyMethod method, String code) {
        Admin admin = requireAdmin(adminId);
        if (!passwordEncoder.matches(password, admin.getPassword())) {
            throw new AppException(ResultCode.OPERATION_FAIL, "当前密码错误");
        }
        mfaService.disableMfa(MfaSubjectType.ADMIN, adminId, method, code);
        return adminSessionService.reissueTokenAfterRevocation(adminId, "管理员关闭两步验证");
    }

    private Admin requireAdmin(Long adminId) {
        Admin admin = adminMapper.selectById(adminId);
        if (admin == null) {
            throw new AppException(ResultCode.USER_NOT_EXIT, "管理员不存在");
        }
        return admin;
    }
}
