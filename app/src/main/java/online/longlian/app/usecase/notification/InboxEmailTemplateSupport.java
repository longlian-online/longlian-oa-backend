package online.longlian.app.usecase.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.util.FileCopyUtils;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * 通知邮件 HTML 模板加载与公共占位符预处理。
 */
final class InboxEmailTemplateSupport {
    private static final Logger log = LoggerFactory.getLogger(InboxEmailTemplateSupport.class);
    private static final Pattern INBOX_NOTIFICATION_PIXEL_URL = Pattern.compile(
            "^https://[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)*(?::[0-9]{1,5})?(?:/[A-Za-z0-9._~/-]*)?$");

    private InboxEmailTemplateSupport() {
    }

    static String loadAndPrepare(ResourceLoader resourceLoader, String templateLocation,
                                 String displayName, String inboxNotificationPixelUrl,
                                 String missingMessage) {
        String raw = load(resourceLoader, templateLocation, missingMessage)
                .replace("${inboxNotificationPixel}", inboxNotificationPixel(inboxNotificationPixelUrl));
        int linkAt = raw.indexOf("${link}");
        if (linkAt < 0 || raw.indexOf("${link}", linkAt + "${link}".length()) >= 0) {
            throw new IllegalStateException(missingMessage);
        }
        String withLink = raw.substring(0, linkAt) + InboxEmailLink.PLACEHOLDER
                + raw.substring(linkAt + "${link}".length());
        return withLink.replace("${displayName}", HtmlUtils.htmlEscape(displayName));
    }

    private static String inboxNotificationPixel(String configured) {
        String url = configured == null ? "" : configured.trim();
        if (url.isEmpty()) {
            return "";
        }
        if (!INBOX_NOTIFICATION_PIXEL_URL.matcher(url).matches()) {
            log.warn("站内通知邮件像素地址无效，已跳过");
            return "";
        }
        return "<img src=\"" + HtmlUtils.htmlEscape(url)
                + "\" alt=\"\" width=\"1\" height=\"1\" style=\"display:block;width:1px;height:1px;border:0;\">";
    }

    private static String load(ResourceLoader resourceLoader, String templateLocation, String missingMessage) {
        Resource resource = resourceLoader.getResource(templateLocation);
        if (!resource.exists()) {
            throw new IllegalStateException(missingMessage);
        }
        try {
            return new String(FileCopyUtils.copyToByteArray(resource.getInputStream()), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException(missingMessage, exception);
        }
    }
}
