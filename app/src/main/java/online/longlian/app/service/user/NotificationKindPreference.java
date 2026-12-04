package online.longlian.app.service.user;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import online.longlian.common.enumeration.InboxNotificationKind;

import java.util.EnumSet;
import java.util.Set;

final class NotificationKindPreference {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private NotificationKindPreference() {
    }

    static Set<InboxNotificationKind> disabled(String config) {
        if (config == null || config.isBlank()) {
            return Set.of();
        }
        JsonNode root;
        try {
            root = OBJECT_MAPPER.readTree(config);
        } catch (JsonProcessingException exception) {
            return Set.of();
        }
        if (root == null || !root.isObject()) {
            return Set.of();
        }
        JsonNode kinds = root.get("notificationKinds");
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
}
