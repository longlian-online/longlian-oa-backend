package online.longlian.app.service.app.user.impl;

import lombok.RequiredArgsConstructor;
import online.longlian.app.pojo.bo.app.user.OrgSimpleInfoBO;
import online.longlian.app.pojo.bo.app.user.UserBindEmailParamsBO;
import online.longlian.app.pojo.bo.app.user.UserChangePasswordParamsBO;
import online.longlian.app.pojo.bo.app.user.UserConfigParamsBO;
import online.longlian.app.pojo.bo.app.user.UserConfigResultBO;
import online.longlian.app.pojo.bo.app.user.UserEmailNotificationRecipientResultBO;
import online.longlian.app.pojo.bo.app.user.UserGetJoinOrgInviteInfoParamsBO;
import online.longlian.app.pojo.bo.app.user.UserGetJoinOrgInviteInfoResultBO;
import online.longlian.app.pojo.bo.app.user.UserGetMyInfoResultBO;
import online.longlian.app.pojo.bo.app.user.UserRegisterByInviteParamsBO;
import online.longlian.app.pojo.bo.app.user.UserResetPasswordParamsBO;
import online.longlian.app.pojo.bo.app.user.UserSwitchOrgParamsBO;
import online.longlian.app.pojo.bo.app.user.UserSwitchOrgResultBO;
import online.longlian.app.pojo.bo.app.user.UserUpdateMyInfoParamsBO;
import online.longlian.app.service.app.user.UserService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 用户服务门面：按生命周期将资料/偏好、密码安全与注册入组委托给同包协作类，不再继承 MyBatis Plus ServiceImpl。
 */
@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    private final UserProfileHandler profileHandler;
    private final UserSecurityHandler securityHandler;
    private final UserOnboardingHandler onboardingHandler;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void resetPassword(UserResetPasswordParamsBO params) {
        securityHandler.resetPassword(params);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void changePassword(UserChangePasswordParamsBO params) {
        securityHandler.changePassword(params);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void bindEmail(UserBindEmailParamsBO params) {
        securityHandler.bindEmail(params);
    }

    @Override
    public UserGetMyInfoResultBO getMyInfo(Long userId) {
        return profileHandler.getMyInfo(userId);
    }

    @Override
    public UserConfigResultBO getConfig(Long userId) {
        return profileHandler.getConfig(userId);
    }

    @Override
    public void replaceConfig(UserConfigParamsBO params) {
        profileHandler.replaceConfig(params);
    }

    @Override
    public void patchConfig(UserConfigParamsBO params) {
        profileHandler.patchConfig(params);
    }

    @Override
    public UserEmailNotificationRecipientResultBO getEmailNotificationRecipient(Long userId) {
        return profileHandler.getEmailNotificationRecipient(userId);
    }

    @Override
    public Map<Long, String> displayNames(Collection<Long> userIds) {
        return profileHandler.displayNames(userIds);
    }

    @Override
    public List<OrgSimpleInfoBO> getMyOrganizations(Long userId) {
        return profileHandler.getMyOrganizations(userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateMyInfo(UserUpdateMyInfoParamsBO params) {
        profileHandler.updateMyInfo(params);
    }

    @Override
    public UserSwitchOrgResultBO switchOrg(UserSwitchOrgParamsBO params) {
        return profileHandler.switchOrg(params);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void registerAndCreateOrganizationByInvite(UserRegisterByInviteParamsBO params) {
        onboardingHandler.registerAndCreateOrganizationByInvite(params);
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void registerAndJoinOrganizationByInvite(UserRegisterByInviteParamsBO params) {
        onboardingHandler.registerAndJoinOrganizationByInvite(params);
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void joinOrganizationByInvite(Long userId, String inviteCode) {
        onboardingHandler.joinOrganizationByInvite(userId, inviteCode);
    }

    @Override
    public UserGetJoinOrgInviteInfoResultBO getJoinOrgInviteInfo(UserGetJoinOrgInviteInfoParamsBO params) {
        return onboardingHandler.getJoinOrgInviteInfo(params);
    }
}
