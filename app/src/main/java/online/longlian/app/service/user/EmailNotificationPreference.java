package online.longlian.app.service.user;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import online.longlian.app.pojo.bo.user.OrganizationEmailNotificationPreferenceBO;
import online.longlian.common.enumeration.InboxNotificationKind;

import java.util.EnumSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

final class EmailNotificationPreference {

    private static final String GLOBAL_ENABLED_KEY = "emailNotificationsEnabled";
    private static final String NOTIFICATION_KINDS_KEY = "notificationKinds";
    private static final String ORGANIZATION_NOTIFICATIONS_KEY = "organizationNotifications";

    private static final Parsed DEFAULT = new Parsed(true, Set.of(), Map.of());

    private EmailNotificationPreference() {
    }

    record Parsed(
            boolean emailNotificationsEnabled,
            Set<InboxNotificationKind> disabledKinds,
            Map<Long, OrganizationEmailNotificationPreferenceBO> organizationPreferences) {
    }

    static Parsed parse(String config, ObjectMapper objectMapper) {
        if (config == null || config.isBlank()) {
            return DEFAULT;
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(config);
        } catch (JsonProcessingException exception) {
            return DEFAULT;
        }
        if (root == null || !root.isObject()) {
            return DEFAULT;
        }
        boolean enabled = parseEnabled(root.get(GLOBAL_ENABLED_KEY));
        Set<InboxNotificationKind> disabledKinds = parseDisabledKinds(root.get(NOTIFICATION_KINDS_KEY));
        Map<Long, OrganizationEmailNotificationPreferenceBO> orgPrefs =
                parseOrganizationPreferences(root.get(ORGANIZATION_NOTIFICATIONS_KEY));
        return new Parsed(enabled, disabledKinds, orgPrefs);
    }

    private static boolean parseEnabled(JsonNode node) {
        return node == null || !node.isBoolean() || node.booleanValue();
    }

    private static Set<InboxNotificationKind> parseDisabledKinds(JsonNode kinds) {
        if (kinds == null || !kinds.isObject()) {
            return Set.of();
        }
        EnumSet<InboxNotificationKind> disabled = EnumSet.noneOf(InboxNotificationKind.class);
        for (InboxNotificationKind kind : InboxNotificationKind.values()) {
            JsonNode value = kinds.get(kind.name());
            if (value != null && value.isBoolean() && !value.booleanValue()) {
                disabled.add(kind);
            }
        }
        return disabled.isEmpty() ? Set.of() : Set.copyOf(disabled);
    }

    private static Map<Long, OrganizationEmailNotificationPreferenceBO> parseOrganizationPreferences(JsonNode orgs) {
        if (orgs == null || !orgs.isObject()) {
            return Map.of();
        }
        Map<Long, OrganizationEmailNotificationPreferenceBO> result = new LinkedHashMap<>();
        Iterator<Map.Entry<String, JsonNode>> fields = orgs.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            Long orgId = parsePositiveOrgId(entry.getKey());
            JsonNode orgNode = entry.getValue();
            if (orgId == null || orgNode == null || !orgNode.isObject()) {
                continue;
            }
            boolean enabled = parseEnabled(orgNode.get(GLOBAL_ENABLED_KEY));
            Set<InboxNotificationKind> disabledKinds = parseDisabledKinds(orgNode.get(NOTIFICATION_KINDS_KEY));
            if (!enabled || !disabledKinds.isEmpty()) {
                result.put(orgId, new OrganizationEmailNotificationPreferenceBO(enabled, disabledKinds));
            }
        }
        return result.isEmpty() ? Map.of() : Map.copyOf(result);
    }

    private static Long parsePositiveOrgId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            long parsed = Long.parseLong(raw);
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException exception) {
            return null;
        }
    }
}
