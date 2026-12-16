package online.longlian.app.service.user;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import online.longlian.app.pojo.bo.user.OrganizationEmailNotificationPreferenceBO;
import online.longlian.common.enumeration.InboxNotificationKind;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EmailNotificationPreferenceTest {
    private static final ObjectMapper OBJECT_MAPPER = JsonMapper.builder().build();

    @Test
    void shouldDefaultToEnabledWithNoDisabledEntriesOnBlankOrMalformedConfig() {
        for (String raw : new String[]{null, " ", "{broken", "null", "[]", "{}"}) {
            var parsed = EmailNotificationPreference.parse(raw, OBJECT_MAPPER);
            assertThat(parsed.emailNotificationsEnabled()).isTrue();
            assertThat(parsed.disabledKinds()).isEmpty();
            assertThat(parsed.organizationPreferences()).isEmpty();
        }
    }

    @Test
    void shouldTreatOnlyExplicitFalseAsDisabledForGlobalSettings() {
        var nonBoolean = EmailNotificationPreference.parse(
                "{\"emailNotificationsEnabled\":\"false\",\"notificationKinds\":[]}", OBJECT_MAPPER);
        assertThat(nonBoolean.emailNotificationsEnabled()).isTrue();
        assertThat(nonBoolean.disabledKinds()).isEmpty();

        var stringKind = EmailNotificationPreference.parse(
                "{\"notificationKinds\":{\"TASK_READY\":\"false\"}}", OBJECT_MAPPER);
        assertThat(stringKind.disabledKinds()).isEmpty();

        var explicit = EmailNotificationPreference.parse(
                "{\"emailNotificationsEnabled\":false,\"notificationKinds\":{\"TASK_READY\":false,\"ITEM_COMPLETED\":true,\"UNKNOWN\":false}}",
                OBJECT_MAPPER);
        assertThat(explicit.emailNotificationsEnabled()).isFalse();
        assertThat(explicit.disabledKinds()).containsExactly(InboxNotificationKind.TASK_READY);
    }

    @Test
    void shouldParseValidOrganizationPreferencesAndIgnoreInvalidOrAllEnabledEntries() {
        String config = """
                {
                  "emailNotificationsEnabled": true,
                  "notificationKinds": {
                    "TASK_READY": false
                  },
                  "organizationNotifications": {
                    "10001": {
                      "emailNotificationsEnabled": false,
                      "notificationKinds": {
                        "TASK_READY": true,
                        "ITEM_COMPLETED": false,
                        "UNKNOWN": false,
                        "TASK_ASSIGNED": "false"
                      }
                    },
                    "10002": {
                      "notificationKinds": {
                        "ITEM_COMPLETED": false
                      }
                    },
                    "10003": {
                      "emailNotificationsEnabled": true,
                      "notificationKinds": {
                        "TASK_READY": true
                      }
                    },
                    "10004": {
                      "emailNotificationsEnabled": "false",
                      "notificationKinds": []
                    },
                    "0": { "emailNotificationsEnabled": false },
                    "-5": { "emailNotificationsEnabled": false },
                    "abc": { "emailNotificationsEnabled": false },
                    "99999999999999999999999": { "emailNotificationsEnabled": false },
                    "10005": null,
                    "10006": "disabled"
                  }
                }
                """;

        var parsed = EmailNotificationPreference.parse(config, OBJECT_MAPPER);

        assertThat(parsed.emailNotificationsEnabled()).isTrue();
        assertThat(parsed.disabledKinds()).containsExactly(InboxNotificationKind.TASK_READY);
        assertThat(parsed.organizationPreferences()).containsOnlyKeys(10001L, 10002L);

        OrganizationEmailNotificationPreferenceBO org1 = parsed.organizationPreferences().get(10001L);
        assertThat(org1.emailNotificationsEnabled()).isFalse();
        assertThat(org1.disabledKinds()).containsExactly(InboxNotificationKind.ITEM_COMPLETED);

        OrganizationEmailNotificationPreferenceBO org2 = parsed.organizationPreferences().get(10002L);
        assertThat(org2.emailNotificationsEnabled()).isTrue();
        assertThat(org2.disabledKinds()).containsExactly(InboxNotificationKind.ITEM_COMPLETED);
    }

    @Test
    void shouldIgnoreNonObjectOrEmptyOrganizationNotificationsNode() {
        assertThat(EmailNotificationPreference.parse("{\"organizationNotifications\":[]}", OBJECT_MAPPER)
                .organizationPreferences()).isEmpty();
        assertThat(EmailNotificationPreference.parse("{\"organizationNotifications\":{}}", OBJECT_MAPPER)
                .organizationPreferences()).isEmpty();
        assertThat(EmailNotificationPreference.parse(
                "{\"organizationNotifications\":{\"\":{\"emailNotificationsEnabled\":false},\"10001\":{}}}", OBJECT_MAPPER)
                .organizationPreferences()).isEmpty();
    }

    @Test
    void shouldHandleNullCollectionsOnRecipientResultBo() {
        var recipient = new online.longlian.app.pojo.bo.user.UserEmailNotificationRecipientResultBO(
                "user@example.com", true, null, null);
        assertThat(recipient.rejectsKind(InboxNotificationKind.TASK_READY)).isFalse();
        assertThat(recipient.rejectsOrg(1L)).isFalse();
        assertThat(recipient.rejectsOrgKind(1L, InboxNotificationKind.TASK_READY)).isFalse();

        var withNullDisabledKinds = new online.longlian.app.pojo.bo.user.UserEmailNotificationRecipientResultBO(
                "user@example.com", true, java.util.Set.of(),
                java.util.Map.of(1L, new OrganizationEmailNotificationPreferenceBO(true, null)));
        assertThat(withNullDisabledKinds.rejectsOrgKind(1L, InboxNotificationKind.TASK_READY)).isFalse();
    }
}
