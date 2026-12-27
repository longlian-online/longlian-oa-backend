package online.longlian.app.usecase.notification;

import online.longlian.app.pojo.bo.notification.NotificationSourceResultBO;
import online.longlian.common.enumeration.InboxNotificationKind;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;

final class InboxEmailLink {
    static final String PLACEHOLDER = "\u0000link\u0000";

    private InboxEmailLink() {
    }

    static String origin(String webUrl) {
        URI uri = parseWebUrl(webUrl);
        if (!isRootHttpOrigin(uri)) {
            throw invalidWebUrl(null);
        }
        return uri.getScheme() + "://" + uri.getRawAuthority();
    }

    private static URI parseWebUrl(String webUrl) {
        if (webUrl == null || webUrl.isBlank() || webUrl.contains("${")) {
            throw invalidWebUrl(null);
        }
        try {
            return URI.create(webUrl.trim());
        } catch (IllegalArgumentException exception) {
            throw invalidWebUrl(exception);
        }
    }

    private static boolean isRootHttpOrigin(URI uri) {
        String scheme = uri.getScheme();
        return ("http".equals(scheme) || "https".equals(scheme)) && hasBareAuthority(uri) && isRootPath(uri.getPath());
    }

    private static boolean hasBareAuthority(URI uri) {
        return uri.getHost() != null && uri.getUserInfo() == null && uri.getRawQuery() == null
                && uri.getRawFragment() == null && uri.getRawAuthority() != null;
    }

    private static boolean isRootPath(String path) {
        return path == null || path.isEmpty() || "/".equals(path);
    }

    private static IllegalStateException invalidWebUrl(Exception cause) {
        return new IllegalStateException("longlian.web-url 无效", cause);
    }

    static String href(String origin, long orgId, String targetPath, long notificationId) {
        if (targetPath == null || !targetPath.startsWith("/dashboard/")) {
            throw new IllegalStateException("来源不可用");
        }
        return UriComponentsBuilder.fromUriString(origin + "/go")
                .queryParam("orgId", orgId)
                .queryParam("notificationId", notificationId)
                .queryParam("target", targetPath)
                .encode().build().toUriString();
    }

    static String groupHref(String origin, long orgId, InboxNotificationKind kind, long sourceId, String targetPath) {
        if (kind == null || targetPath == null || !targetPath.startsWith("/dashboard/")) {
            throw new IllegalStateException("来源不可用");
        }
        return UriComponentsBuilder.fromUriString(origin + "/go")
                .queryParam("orgId", orgId)
                .queryParam("kind", kind.name())
                .queryParam("sourceId", sourceId)
                .queryParam("target", targetPath)
                .encode().build().toUriString();
    }

    static String href(String origin, InboxNotificationKind kind, long orgId,
                       NotificationSourceResultBO source, long sourceId, long notificationId) {
        if (kind == InboxNotificationKind.JOIN_APPLICATION || kind == InboxNotificationKind.DELETION_REQUEST) {
            String idName = kind == InboxNotificationKind.JOIN_APPLICATION ? "applicationId" : "requestId";
            return UriComponentsBuilder.fromUriString(origin + "/go")
                    .queryParam("type", kind.name())
                    .queryParam("orgId", orgId)
                    .queryParam(idName, sourceId)
                    .queryParam("notificationId", notificationId)
                    .encode().build().toUriString();
        }
        if (kind == InboxNotificationKind.PROJECT_LEADER_TRANSFERRED) {
            if (source.getProjectId() == null) {
                throw new IllegalStateException("来源不可用");
            }
            return UriComponentsBuilder.fromUriString(origin + "/go")
                    .queryParam("type", kind.name())
                    .queryParam("orgId", orgId)
                    .queryParam("projectId", source.getProjectId())
                    .queryParam("notificationId", notificationId)
                    .encode().build().toUriString();
        }
        if (source.getProjectId() == null || source.getItemId() == null) {
            throw new IllegalStateException("来源不可用");
        }
        UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(origin + "/go")
                .queryParam("type", kind.name())
                .queryParam("orgId", orgId)
                .queryParam("projectId", source.getProjectId())
                .queryParam("itemId", source.getItemId());
        if (kind == InboxNotificationKind.TASK_READY || kind == InboxNotificationKind.TASK_ASSIGNED) {
            builder.queryParam("taskInstanceId", sourceId);
        } else if (kind == InboxNotificationKind.TASK_REJECTED) {
            // 打回通知的 sourceId 是提交记录，跳转需要提交所属的任务实例。
            if (source.getTaskInstanceId() == null) {
                throw new IllegalStateException("来源不可用");
            }
            builder.queryParam("taskInstanceId", source.getTaskInstanceId());
        }
        return builder.queryParam("notificationId", notificationId).encode().build().toUriString();
    }
}
