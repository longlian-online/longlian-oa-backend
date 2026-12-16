package online.longlian.app.infra.webhook;

import org.springframework.util.StringUtils;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;

/**
 * Webhook URL 合法性与 SSRF 防护校验器。
 */
public final class WebhookUrlValidator {

    private WebhookUrlValidator() {
    }

    /**
     * 校验配置的 Webhook URL：默认仅允许不带 userinfo 的 HTTPS 443 公网地址。
     */
    public static URI validateConfiguredUrl(String rawUrl) {
        return validateConfiguredUrl(rawUrl, false);
    }

    /**
     * 校验配置的 Webhook URL；当 allowHttp=true 时允许 HTTP 协议与自定义端口，但仍拒绝本地/内网域名。
     */
    public static URI validateConfiguredUrl(String rawUrl, boolean allowHttp) {
        URI uri = parseUri(rawUrl);
        validateScheme(uri.getScheme(), allowHttp);
        validateAuthority(uri, allowHttp);
        return uri;
    }

    private static URI parseUri(String rawUrl) {
        if (!StringUtils.hasText(rawUrl)) {
            throw new IllegalArgumentException("Webhook URL 不能为空");
        }
        try {
            return new URI(rawUrl.trim());
        } catch (URISyntaxException exception) {
            throw new IllegalArgumentException("Webhook URL 格式无效");
        }
    }

    private static void validateScheme(String scheme, boolean allowHttp) {
        if (allowHttp) {
            if (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) {
                throw new IllegalArgumentException("Webhook URL 仅支持 HTTP/HTTPS 协议");
            }
            return;
        }
        if (!"https".equalsIgnoreCase(scheme)) {
            throw new IllegalArgumentException("Webhook URL 仅支持 HTTPS 协议");
        }
    }

    private static void validateAuthority(URI uri, boolean allowHttp) {
        if (uri.getRawUserInfo() != null) {
            throw new IllegalArgumentException("Webhook URL 不允许包含用户信息");
        }
        String host = uri.getHost();
        if (!StringUtils.hasText(host)) {
            throw new IllegalArgumentException("Webhook URL 缺少有效主机名");
        }
        int port = uri.getPort();
        if (!allowHttp && port != -1 && port != 443) {
            throw new IllegalArgumentException("Webhook URL 仅允许 443 端口");
        }
        if (isLocalOrInternalHost(host)) {
            throw new IllegalArgumentException("Webhook URL 不允许指向本地或内网域名");
        }
    }

    private static boolean isLocalOrInternalHost(String host) {
        String normalized = host.endsWith(".") ? host.substring(0, host.length() - 1) : host;
        String lower = normalized.toLowerCase(java.util.Locale.ROOT);
        return "localhost".equals(lower)
                || lower.endsWith(".localhost")
                || lower.endsWith(".local")
                || lower.endsWith(".internal");
    }

    /**
     * 解析并校验所有目标 IP，拒绝内网、环回、云元数据等保留地址（防 DNS Rebinding）。
     */
    public static List<InetAddress> resolveAndValidatePublicAddresses(String host) throws UnknownHostException {
        InetAddress[] addresses = InetAddress.getAllByName(host);
        if (addresses.length == 0) {
            throw new UnknownHostException("域名未解析到任何 IP 地址: " + host); // skipcq: TCV-001 JDK InetAddress.getAllByName 非空或抛异常
        }
        for (InetAddress address : addresses) {
            if (isForbiddenAddress(address)) {
                throw new SecurityException("目标地址被 SSRF 防护策略拒绝");
            }
        }
        return Arrays.asList(addresses);
    }

    public static boolean isForbiddenAddress(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] raw = address.getAddress();
        if (raw.length == 4) {
            return isForbiddenIpv4(raw);
        }
        if (address instanceof Inet6Address) {
            return isForbiddenIpv6(raw);
        }
        return true; // skipcq: TCV-001 仅存在 IPv4 与 IPv6 两种 InetAddress 子类
    }

    private static boolean isForbiddenIpv4(byte[] ip) {
        int b0 = ip[0] & 0xFF;
        int b1 = ip[1] & 0xFF;
        int b2 = ip[2] & 0xFF;
        // 0.0.0.0/8 (本网络)
        if (b0 == 0) {
            return true;
        }
        // 100.64.0.0/10 (CGNAT)
        if (b0 == 100 && b1 >= 64 && b1 <= 127) {
            return true;
        }
        // 169.254.0.0/16 (链路本地/云元数据)
        if (b0 == 169 && b1 == 254) {
            return true; // skipcq: TCV-001 已由前置 isLinkLocalAddress() 拦截，此处作兜底防御
        }
        // 192.0.0.0/24 (IETF 协议保留) 与 192.0.2.0/24 (TEST-NET-1)
        if (b0 == 192 && b1 == 0 && (b2 == 0 || b2 == 2)) {
            return true;
        }
        // 198.18.0.0/15 (基准测试) 与 198.51.100.0/24 (TEST-NET-2)
        if (b0 == 198 && (b1 == 18 || b1 == 19 || (b1 == 51 && b2 == 100))) {
            return true;
        }
        // 203.0.113.0/24 (TEST-NET-3)
        if (b0 == 203 && b1 == 0 && b2 == 113) {
            return true;
        }
        // 224.0.0.0/4+ (组播与保留段)
        if (b0 >= 224) {
            return true;
        }
        return false;
    }

    private static boolean isForbiddenIpv6(byte[] ip) {
        int b0 = ip[0] & 0xFF;
        int b1 = ip[1] & 0xFF;
        int b2 = ip[2] & 0xFF;
        int b3 = ip[3] & 0xFF;
        // fc00::/7 (Unique Local Address)
        if ((b0 & 0xFE) == 0xFC) {
            return true;
        }
        // fe80::/10 (Link-local)
        if (b0 == 0xFE && (b1 & 0xC0) == 0x80) {
            return true; // skipcq: TCV-001 已由前置 isLinkLocalAddress() 拦截，此处作兜底防御
        }
        // 64:ff9b::/96 (NAT64 Well-Known) 与 64:ff9b:1::/48 (NAT64 Local-Use)
        if (b0 == 0x00 && b1 == 0x64 && b2 == 0xFF && b3 == 0x9B) {
            boolean wellKnown = isAllZero(ip, 4, 12);
            boolean localUse = (ip[4] & 0xFF) == 0x00 && (ip[5] & 0xFF) == 0x01;
            if (wellKnown || localUse) {
                return true;
            }
        }
        // 100::/64 (Discard-Only)
        if (b0 == 0x01 && b1 == 0x00 && isAllZero(ip, 2, 8)) {
            return true;
        }
        // 2001::/32 (Teredo) 与 2001:db8::/32 (Documentation)
        if (b0 == 0x20 && b1 == 0x01 && ((b2 == 0x00 && b3 == 0x00) || (b2 == 0x0D && b3 == 0xB8))) {
            return true;
        }
        // 2002::/16 (6to4)
        if (b0 == 0x20 && b1 == 0x02) {
            return true;
        }
        // ::/96 (IPv4-compatible)、::ffff:0:0/96 (IPv4-mapped)、::ffff:0:0:0/96 (IPv4-translated)
        if (isAllZero(ip, 0, 8)) {
            boolean ipv4Compat = isAllZero(ip, 8, 12);
            boolean ipv4Mapped = isAllZero(ip, 8, 10) && (ip[10] & 0xFF) == 0xFF && (ip[11] & 0xFF) == 0xFF;
            boolean ipv4Translated = (ip[8] & 0xFF) == 0xFF && (ip[9] & 0xFF) == 0xFF && isAllZero(ip, 10, 12);
            if (ipv4Compat || ipv4Mapped || ipv4Translated) {
                return true;
            }
        }
        return false;
    }

    private static boolean isAllZero(byte[] bytes, int fromInclusive, int toExclusive) {
        for (int i = fromInclusive; i < toExclusive; i++) {
            if (bytes[i] != 0) {
                return false;
            }
        }
        return true;
    }
}
