package online.longlian.app.pojo.bo.user;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import online.longlian.common.enumeration.InboxNotificationKind;

import java.util.Map;
import java.util.Set;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserEmailNotificationRecipientResultBO {
    private String email;
    private boolean emailNotificationsEnabled;
    private Set<InboxNotificationKind> disabledKinds;
    private Map<Long, OrganizationEmailNotificationPreferenceBO> organizationPreferences;

    public UserEmailNotificationRecipientResultBO(String email, boolean emailNotificationsEnabled) {
        this(email, emailNotificationsEnabled, Set.of(), Map.of());
    }

    public UserEmailNotificationRecipientResultBO(String email, boolean emailNotificationsEnabled,
                                                  Set<InboxNotificationKind> disabledKinds) {
        this(email, emailNotificationsEnabled, disabledKinds, Map.of());
    }

    public boolean rejectsOrg(Long orgId) {
        if (orgId == null || organizationPreferences == null) {
            return false;
        }
        OrganizationEmailNotificationPreferenceBO preference = organizationPreferences.get(orgId);
        return preference != null && !preference.emailNotificationsEnabled();
    }

    public boolean rejectsKind(InboxNotificationKind kind) {
        return disabledKinds != null && disabledKinds.contains(kind);
    }

    public boolean rejectsOrgKind(Long orgId, InboxNotificationKind kind) {
        if (orgId == null || organizationPreferences == null) {
            return false;
        }
        OrganizationEmailNotificationPreferenceBO preference = organizationPreferences.get(orgId);
        return preference != null
                && preference.disabledKinds() != null
                && preference.disabledKinds().contains(kind);
    }
}
