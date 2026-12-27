package online.longlian.app.usecase.notification;

import online.longlian.app.pojo.bo.notification.CollaborationNotificationKindMetaBO;
import online.longlian.app.pojo.bo.notification.NotificationResolvedSourceBO;
import online.longlian.app.pojo.bo.notification.NotificationSourceRefBO;
import online.longlian.common.enumeration.InboxNotificationKind;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 协作通知类型注册表：启动时校验枚举全覆盖，对外提供目录元数据与按类型分组的批量来源解析。
 */
@Component
public class CollaborationNotificationRegistry {

    static final String UNAVAILABLE_MESSAGE = "通知关联内容已不可访问";

    private final Map<InboxNotificationKind, CollaborationNotificationSpec> specs;

    public CollaborationNotificationRegistry(List<CollaborationNotificationSpec> specList) {
        Map<InboxNotificationKind, CollaborationNotificationSpec> indexed = new EnumMap<>(InboxNotificationKind.class);
        for (CollaborationNotificationSpec spec : specList) {
            InboxNotificationKind kind = spec.kind();
            if (kind == null) {
                throw new IllegalStateException("协作通知 Spec 缺少类型");
            }
            if (indexed.put(kind, spec) != null) {
                throw new IllegalStateException("协作通知类型存在重复 Spec：" + kind);
            }
        }
        for (InboxNotificationKind kind : InboxNotificationKind.values()) {
            if (!indexed.containsKey(kind)) {
                throw new IllegalStateException("协作通知类型缺少 Spec：" + kind);
            }
        }
        this.specs = Map.copyOf(indexed);
    }

    public List<CollaborationNotificationKindMetaBO> listKinds() {
        List<CollaborationNotificationKindMetaBO> result = new ArrayList<>(InboxNotificationKind.values().length);
        for (InboxNotificationKind kind : InboxNotificationKind.values()) {
            CollaborationNotificationSpec spec = specs.get(kind);
            result.add(new CollaborationNotificationKindMetaBO(kind, spec.label(), spec.preferenceHint()));
        }
        return result;
    }

    public String label(InboxNotificationKind kind) {
        CollaborationNotificationSpec spec = specs.get(kind);
        return spec != null ? spec.label() : kind.getDesc();
    }

    public EmailGroupingPolicy emailGroupingPolicy(InboxNotificationKind kind) {
        CollaborationNotificationSpec spec = kind == null ? null : specs.get(kind);
        EmailGroupingPolicy policy = spec == null ? null : spec.emailGroupingPolicy();
        return policy != null ? policy : EmailGroupingPolicy.INDIVIDUAL;
    }

    public Map<Long, NotificationResolvedSourceBO> resolve(Long orgId, List<NotificationSourceRefBO> refs) {
        if (refs == null || refs.isEmpty()) {
            return Map.of();
        }
        Map<InboxNotificationKind, List<NotificationSourceRefBO>> groups = refs.stream()
                .collect(Collectors.groupingBy(NotificationSourceRefBO::getKind,
                        () -> new EnumMap<>(InboxNotificationKind.class), Collectors.toList()));
        Map<Long, NotificationResolvedSourceBO> results = new HashMap<>();
        for (var group : groups.entrySet()) {
            CollaborationNotificationSpec spec = specs.get(group.getKey());
            if (spec == null) {
                throw new IllegalStateException("协作通知类型未注册：" + group.getKey());
            }
            List<Long> sourceIds = group.getValue().stream()
                    .map(NotificationSourceRefBO::getSourceId)
                    .distinct()
                    .toList();
            Map<Long, NotificationResolvedSourceBO> resolved = spec.resolve(orgId, sourceIds);
            for (NotificationSourceRefBO ref : group.getValue()) {
                NotificationResolvedSourceBO entry = resolved.get(ref.getSourceId());
                results.put(ref.getNotificationId(),
                        entry != null ? entry : unavailable(spec.label()));
            }
        }
        return results;
    }

    public static NotificationResolvedSourceBO unavailable(String label) {
        return new NotificationResolvedSourceBO(null, List.of(), label, UNAVAILABLE_MESSAGE, null, null);
    }
}
