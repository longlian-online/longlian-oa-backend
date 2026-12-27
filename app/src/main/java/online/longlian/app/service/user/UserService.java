package online.longlian.app.service.user;

import lombok.RequiredArgsConstructor;
import online.longlian.app.pojo.bo.user.OrgSimpleInfoBO;
import online.longlian.app.pojo.bo.user.UserBindEmailParamsBO;
import online.longlian.app.pojo.bo.user.UserChangePasswordParamsBO;
import online.longlian.app.pojo.bo.user.UserConfigParamsBO;
import online.longlian.app.pojo.bo.user.UserConfigResultBO;
import online.longlian.app.pojo.bo.user.UserEmailNotificationRecipientResultBO;
import online.longlian.app.pojo.bo.user.UserGetJoinOrgInviteInfoParamsBO;
import online.longlian.app.pojo.bo.user.UserGetJoinOrgInviteInfoResultBO;
import online.longlian.app.pojo.bo.user.UserGetMyInfoResultBO;
import online.longlian.app.pojo.bo.user.UserRegisterByInviteParamsBO;
import online.longlian.app.pojo.bo.user.UserResetPasswordParamsBO;
import online.longlian.app.pojo.bo.user.UserSwitchOrgParamsBO;
import online.longlian.app.pojo.bo.user.UserSwitchOrgResultBO;
import online.longlian.app.pojo.bo.user.UserUpdateMyInfoParamsBO;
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
public class UserService {

    private final UserProfileHandler profileHandler;
    private final UserSecurityHandler securityHandler;
    private final UserOnboardingHandler onboardingHandler;

    @Transactional(rollbackFor = Exception.class)
    public void resetPassword(UserResetPasswordParamsBO params) {
        securityHandler.resetPassword(params);
    }

    @Transactional(rollbackFor = Exception.class)
    public void changePassword(UserChangePasswordParamsBO params) {
        securityHandler.changePassword(params);
    }

    @Transactional(rollbackFor = Exception.class)
    public void bindEmail(UserBindEmailParamsBO params) {
        securityHandler.bindEmail(params);
    }

    public UserGetMyInfoResultBO getMyInfo(Long userId) {
        return profileHandler.getMyInfo(userId);
    }

    public UserConfigResultBO getConfig(Long userId) {
        return profileHandler.getConfig(userId);
    }

    public void replaceConfig(UserConfigParamsBO params) {
        profileHandler.replaceConfig(params);
    }

    public void patchConfig(UserConfigParamsBO params) {
        profileHandler.patchConfig(params);
    }

    public UserEmailNotificationRecipientResultBO getEmailNotificationRecipient(Long userId) {
        return profileHandler.getEmailNotificationRecipient(userId);
    }

    public Map<Long, UserEmailNotificationRecipientResultBO> getEmailNotificationRecipients(Collection<Long> userIds) {
        return profileHandler.getEmailNotificationRecipients(userIds);
    }

    public Map<Long, String> displayNames(Collection<Long> userIds) {
        return profileHandler.displayNames(userIds);
    }

    public List<OrgSimpleInfoBO> getMyOrganizations(Long userId) {
        return profileHandler.getMyOrganizations(userId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateMyInfo(UserUpdateMyInfoParamsBO params) {
        profileHandler.updateMyInfo(params);
    }

    public UserSwitchOrgResultBO switchOrg(UserSwitchOrgParamsBO params) {
        return profileHandler.switchOrg(params);
    }

    @Transactional(rollbackFor = Exception.class)
    public void registerAndCreateOrganizationByInvite(UserRegisterByInviteParamsBO params) {
        onboardingHandler.registerAndCreateOrganizationByInvite(params);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void registerAndJoinOrganizationByInvite(UserRegisterByInviteParamsBO params) {
        onboardingHandler.registerAndJoinOrganizationByInvite(params);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void joinOrganizationByInvite(Long userId, String inviteCode) {
        onboardingHandler.joinOrganizationByInvite(userId, inviteCode);
    }

    public UserGetJoinOrgInviteInfoResultBO getJoinOrgInviteInfo(UserGetJoinOrgInviteInfoParamsBO params) {
        return onboardingHandler.getJoinOrgInviteInfo(params);
    }
}
