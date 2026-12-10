package online.longlian.app.service.admin.account;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import online.longlian.app.common.enumeration.MfaSubjectType;
import online.longlian.app.common.exception.AppException;
import online.longlian.app.common.result.ResultCode;
import online.longlian.app.mapper.UserMapper;
import online.longlian.app.pojo.bo.common.PageParamsBO;
import online.longlian.app.pojo.bo.common.PageResultBO;
import online.longlian.app.pojo.entity.User;
import online.longlian.app.pojo.vo.admin.AdminUserSecurityVO;
import online.longlian.app.service.auth.TokenBlacklistService;
import online.longlian.app.service.auth.mfa.MfaService;
import online.longlian.app.service.auth.session.SessionService;
import online.longlian.common.enumeration.TokenType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Set;

/**
 * 平台管理端用户安全管理（仅查询基础账号信息与重置两步验证，不访问任何组织业务数据）。
 */
@Service
@RequiredArgsConstructor
public class AdminUserSecurityService {

    private final UserMapper userMapper;
    private final MfaService mfaService;
    private final SessionService sessionService;
    private final TokenBlacklistService tokenBlacklistService;

    public PageResultBO<AdminUserSecurityVO> listUsers(String keyword, PageParamsBO pageParams) {
        Page<User> page = new Page<>(pageParams.getPageNum(), pageParams.getPageSize());
        Page<User> userPage = userMapper.selectPageForAdminSecurity(page, keyword);
        List<Long> userIds = userPage.getRecords().stream().map(User::getId).toList();
        Set<Long> mfaEnabledIds = mfaService.findEnabledSubjectIds(MfaSubjectType.USER, userIds);

        List<AdminUserSecurityVO> list = userPage.getRecords().stream()
                .map(user -> AdminUserSecurityVO.builder()
                        .id(user.getId())
                        .username(user.getUsername())
                        .nickname(user.getNickname())
                        .email(user.getEmail())
                        .status(user.getStatus() == null ? null : user.getStatus().getCode())
                        .mfaEnabled(mfaEnabledIds.contains(user.getId()))
                        .createdAt(user.getCreatedAt())
                        .build())
                .toList();
        return new PageResultBO<>(list, userPage.getTotal());
    }

    @Transactional(rollbackFor = Exception.class)
    public void resetUserMfa(Long userId, Long operatorAdminId, String reason) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new AppException(ResultCode.USER_NOT_EXIT, "用户不存在");
        }
        mfaService.resetByAdmin(
                MfaSubjectType.USER,
                userId,
                operatorAdminId,
                reason,
                user.getEmail(),
                user.getUsername()
        );
        sessionService.revokeRefreshSessions(userId);
        tokenBlacklistService.blacklistAllUserTokens(TokenType.User, userId, "管理员重置两步验证");
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    sessionService.clearUserSessionCache(userId);
                }
            });
        } else {
            sessionService.clearUserSessionCache(userId);
        }
    }
}
