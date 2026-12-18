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

    private record Ipv4Cidr(int network, int mask) {
        static Ipv4Cidr of(int a, int b, int c, int d, int prefixBits) {
            int mask = prefixBits == 0 ? 0 : -1 << (32 - prefixBits);
            int addr = (a << 24) | (b << 16) | (c << 8) | d;
            return new Ipv4Cidr(addr & mask, mask);
        }

        boolean contains(int address) {
            return (address & mask) == network;
        }
    }

    private record Ipv6Cidr(byte[] prefix, int prefixBits) {
        boolean contains(byte[] ip) {
            int fullBytes = prefixBits / 8;
            for (int i = 0; i < fullBytes; i++) {
                if (ip[i] != prefix[i]) {
                    return false;
                }
            }
            int remainingBits = prefixBits % 8;
            if (remainingBits == 0) {
                return true;
            }
            int mask = (0xFF << (8 - remainingBits)) & 0xFF;
            return (ip[fullBytes] & mask) == (prefix[fullBytes] & mask);
        }
    }

    private static final List<Ipv4Cidr> FORBIDDEN_IPV4_CIDRS = List.of(
            Ipv4Cidr.of(0, 0, 0, 0, 8),         // 本网络
            Ipv4Cidr.of(100, 64, 0, 0, 10),     // CGNAT
            Ipv4Cidr.of(169, 254, 0, 0, 16),    // 链路本地/云元数据
            Ipv4Cidr.of(192, 0, 0, 0, 24),      // IETF 协议保留
            Ipv4Cidr.of(192, 0, 2, 0, 24),      // TEST-NET-1
            Ipv4Cidr.of(198, 18, 0, 0, 15),     // 基准测试
            Ipv4Cidr.of(198, 51, 100, 0, 24),   // TEST-NET-2
            Ipv4Cidr.of(203, 0, 113, 0, 24),    // TEST-NET-3
            Ipv4Cidr.of(224, 0, 0, 0, 3)        // 224.0.0.0/4 组播与 240.0.0.0/4 保留段
    );

    private static final List<Ipv6Cidr> FORBIDDEN_IPV6_CIDRS = List.of(
            new Ipv6Cidr(new byte[]{(byte) 0xFC}, 7),                                                             // fc00::/7 ULA
            new Ipv6Cidr(new byte[]{(byte) 0xFE, (byte) 0x80}, 10),                                               // fe80::/10 Link-local
            new Ipv6Cidr(new byte[]{0x00, 0x64, (byte) 0xFF, (byte) 0x9B, 0, 0, 0, 0, 0, 0, 0, 0}, 96),           // 64:ff9b::/96 NAT64 Well-Known
            new Ipv6Cidr(new byte[]{0x00, 0x64, (byte) 0xFF, (byte) 0x9B, 0x00, 0x01}, 48),                       // 64:ff9b:1::/48 NAT64 Local-Use
            new Ipv6Cidr(new byte[]{0x01, 0x00, 0, 0, 0, 0, 0, 0}, 64),                                           // 100::/64 Discard-Only
            new Ipv6Cidr(new byte[]{0x20, 0x01, 0x00, 0x00}, 32),                                                 // 2001::/32 Teredo
            new Ipv6Cidr(new byte[]{0x20, 0x01, 0x0D, (byte) 0xB8}, 32),                                          // 2001:db8::/32 Documentation
            new Ipv6Cidr(new byte[]{0x20, 0x02}, 16),                                                             // 2002::/16 6to4
            new Ipv6Cidr(new byte[12], 96),                                                                       // ::/96 IPv4-compatible
            new Ipv6Cidr(new byte[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0, (byte) 0xFF, (byte) 0xFF}, 96),                 // ::ffff:0:0/96 IPv4-mapped
            new Ipv6Cidr(new byte[]{0, 0, 0, 0, 0, 0, 0, 0, (byte) 0xFF, (byte) 0xFF, 0, 0}, 96)                  // ::ffff:0:0:0/96 IPv4-translated
    );

    private static boolean isForbiddenIpv4(byte[] ip) {
        int addr = ((ip[0] & 0xFF) << 24)
                | ((ip[1] & 0xFF) << 16)
                | ((ip[2] & 0xFF) << 8)
                | (ip[3] & 0xFF);
        for (Ipv4Cidr cidr : FORBIDDEN_IPV4_CIDRS) {
            if (cidr.contains(addr)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isForbiddenIpv6(byte[] ip) {
        for (Ipv6Cidr cidr : FORBIDDEN_IPV6_CIDRS) {
            if (cidr.contains(ip)) {
                return true;
            }
        }
        return false;
    }
}
