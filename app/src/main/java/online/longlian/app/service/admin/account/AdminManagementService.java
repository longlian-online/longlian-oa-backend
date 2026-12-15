package online.longlian.app.service.admin.account;

import online.longlian.app.common.enumeration.AdminRole;
import online.longlian.app.common.enumeration.MfaSubjectType;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.AdminMapper;
import online.longlian.app.pojo.bo.admin.AdminCreateParamsBO;
import online.longlian.app.pojo.bo.admin.AdminListParamsBO;
import online.longlian.app.pojo.bo.admin.AdminListResultBO;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.entity.Admin;
import online.longlian.app.service.auth.TokenBlacklistService;
import online.longlian.app.service.auth.mfa.MfaService;
import online.longlian.common.enumeration.TokenType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Service
@AllArgsConstructor
public class AdminManagementService {

    private static final String ROLE_ROOT = AdminRole.ROOT.getValue();
    private static final String ROLE_NORMAL = AdminRole.NORMAL.getValue();

    private final AdminMapper adminMapper;
    private final PasswordEncoder passwordEncoder;
    private final TokenBlacklistService tokenBlacklistService;
    private final MfaService mfaService;
    private final Clock clock;

    @Transactional(rollbackFor = Exception.class)
    public Long createInternal(@NonNull AdminCreateParamsBO params, @NonNull String role) {
        AdminRole.fromValue(role);
        Admin existAdmin = adminMapper.selectOne(
                new LambdaQueryWrapper<Admin>()
                        .eq(Admin::getUsername, params.getUsername())
                        .last("LIMIT 1")
        );
        if (existAdmin != null) {
            throw new AppException(ResultCode.OPERATION_FAIL, "用户名已存在");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        Admin admin = Admin.builder()
                .username(params.getUsername())
                .password(passwordEncoder.encode(params.getPassword()))
                .role(role)
                .createdAt(now)
                .updatedAt(now)
                .build();
        adminMapper.insert(admin);

        return admin.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public Long create(@NonNull AdminCreateParamsBO params, @NonNull Long operatorId) {
        Admin operator = adminMapper.selectById(operatorId);
        if (operator == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "操作者不存在");
        }
        if (!ROLE_ROOT.equals(operator.getRole())) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "只有root管理员可以创建新管理员");
        }

        return createInternal(params, ROLE_NORMAL);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(@NonNull Long id, @NonNull Long operatorId) {
        // 校验操作者权限
        Admin operator = adminMapper.selectById(operatorId);
        if (operator == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "操作者不存在");
        }
        if (!ROLE_ROOT.equals(operator.getRole())) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "只有root管理员可以删除管理员");
        }

        // 检查被删除的管理员是否存在
        Admin targetAdmin = adminMapper.selectById(id);
        if (targetAdmin == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "管理员不存在");
        }

        // 不能删除 root 管理员
        if (ROLE_ROOT.equals(targetAdmin.getRole())) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "不能删除root管理员");
        }

        // 不能删除自己
        if (id.equals(operatorId)) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "不能删除自己");
        }

        // 将该管理员的所有 token 加入黑名单
        tokenBlacklistService.blacklistAllUserTokens(TokenType.Admin, id, "管理员账号被删除");

        // 逻辑删除
        adminMapper.update(
                null,
                new LambdaUpdateWrapper<Admin>()
                        .eq(Admin::getId, id)
                        .set(Admin::getDeletedAt, LocalDateTime.now(clock))
        );
    }

    public PageResultBO<AdminListResultBO> list(@NonNull AdminListParamsBO params) {
        Page<Admin> page = new Page<>(
                params.getPage().getPageNum(),
                params.getPage().getPageSize()
        );

        Page<Admin> adminPage = new LambdaQueryChainWrapper<>(this.adminMapper)
                .select(Admin::getId, Admin::getUsername, Admin::getRole, Admin::getLastLoginAt, Admin::getCreatedAt)
                .orderByDesc(Admin::getCreatedAt)
                .page(page);

        List<Long> adminIds = adminPage.getRecords().stream().map(Admin::getId).toList();
        Set<Long> mfaEnabledIds = mfaService.findEnabledSubjectIds(MfaSubjectType.ADMIN, adminIds);

        List<AdminListResultBO> list = adminPage.getRecords().stream()
                .map(admin -> AdminListResultBO.builder()
                        .id(admin.getId())
                        .username(admin.getUsername())
                        .role(admin.getRole())
                        .lastLoginAt(admin.getLastLoginAt())
                        .createdAt(admin.getCreatedAt())
                        .mfaEnabled(mfaEnabledIds.contains(admin.getId()))
                        .build())
                .toList();

        return new PageResultBO<>(list, adminPage.getTotal());
    }

    @Transactional(rollbackFor = Exception.class)
    public void resetMfa(@NonNull Long targetAdminId, @NonNull Long operatorId, @NonNull String reason) {
        Admin operator = adminMapper.selectById(operatorId);
        if (operator == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "操作者不存在");
        }
        if (!ROLE_ROOT.equals(operator.getRole())) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "只有root管理员可以重置管理员两步验证");
        }
        if (targetAdminId.equals(operatorId)) {
            throw new AppException(ResultCode.UNAUTHORIZED_OPERATION, "不能重置自己的两步验证");
        }
        Admin targetAdmin = adminMapper.selectById(targetAdminId);
        if (targetAdmin == null) {
            throw new AppException(ResultCode.DATA_NOT_EXIT, "管理员不存在");
        }
        mfaService.resetByAdmin(MfaSubjectType.ADMIN, targetAdminId, operatorId, reason, null, targetAdmin.getUsername());
        tokenBlacklistService.blacklistAllUserTokens(TokenType.Admin, targetAdminId, "管理员两步验证已重置");
    }
}
