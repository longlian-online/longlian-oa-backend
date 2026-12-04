package online.longlian.app.pojo.bo.user;

import online.longlian.common.enumeration.InboxNotificationKind;

import java.util.Set;

public record OrganizationEmailNotificationPreferenceBO(
        boolean emailNotificationsEnabled,
        Set<InboxNotificationKind> disabledKinds) {
}
