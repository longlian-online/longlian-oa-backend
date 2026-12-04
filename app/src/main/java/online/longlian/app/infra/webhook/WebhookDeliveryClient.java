package online.longlian.app.infra.webhook;

import lombok.RequiredArgsConstructor;
import online.longlian.app.common.properties.WebhookProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.net.SocketFactory;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.List;

/**
 * Webhook HTTP 投递客户端：内置 SSRF DNS Pinning、禁止重定向、超时截断与 HMAC-SHA256 签名。
 */
@Component
public class WebhookDeliveryClient {

    public static final String HEADER_EVENT = "X-Longlian-Event";
    public static final String HEADER_DELIVERY = "X-Longlian-Delivery";
    public static final String HEADER_TIMESTAMP = "X-Longlian-Timestamp";
    public static final String HEADER_SIGNATURE = "X-Longlian-Signature";

    private static final int MAX_RESPONSE_BYTES = 4096;
    private static final int SNIPPET_LIMIT = 500;

    private final WebhookProperties properties;
    private final WebhookSecretEncryptor secretEncryptor;
    private final Clock clock;
    private final ConnectionOpener connectionOpener;

    @FunctionalInterface
    interface ConnectionOpener {
        HttpURLConnection open(URI uri) throws IOException;
    }

    @Autowired
    public WebhookDeliveryClient(WebhookProperties properties, WebhookSecretEncryptor secretEncryptor, Clock clock) {
        this(properties, secretEncryptor, clock, uri -> (HttpURLConnection) uri.toURL().openConnection());
    }

    WebhookDeliveryClient(WebhookProperties properties, WebhookSecretEncryptor secretEncryptor,
                          Clock clock, ConnectionOpener connectionOpener) {
        this.properties = properties;
        this.secretEncryptor = secretEncryptor;
        this.clock = clock;
        this.connectionOpener = connectionOpener;
    }

    public WebhookHttpResult send(String targetUrl, String secretEncrypted,
                                  String eventType, String deliveryId, String jsonBody) throws IOException {
        return send(targetUrl, secretEncrypted, eventType, deliveryId, jsonBody, false);
    }

    public WebhookHttpResult send(String targetUrl, String secretEncrypted,
                                  String eventType, String deliveryId, String jsonBody,
                                  boolean allowHttp) throws IOException {
        URI uri = WebhookUrlValidator.validateConfiguredUrl(targetUrl, allowHttp);
        String host = uri.getHost();
        List<InetAddress> addresses = WebhookUrlValidator.resolveAndValidatePublicAddresses(host);
        InetAddress pinnedAddress = addresses.get(0);
        HttpURLConnection connection = connectionOpener.open(uri);
        return sendToConnection(connection, pinnedAddress, host, secretEncrypted, eventType, deliveryId, jsonBody);
    }

    WebhookHttpResult sendToConnection(HttpURLConnection connection, InetAddress pinnedAddress, String host,
                                       String secretEncrypted, String eventType, String deliveryId,
                                       String jsonBody) throws IOException {
        String secret = secretEncryptor.decrypt(secretEncrypted);
        long timestamp = clock.instant().getEpochSecond();
        String signature = sign(secret, timestamp, jsonBody);

        long startNanos = System.nanoTime();
        connection.setInstanceFollowRedirects(false);
        connection.setRequestMethod("POST");
        connection.setDoOutput(true);
        connection.setConnectTimeout(properties.getConnectTimeoutMs());
        connection.setReadTimeout(properties.getReadTimeoutMs());
        if (connection instanceof HttpsURLConnection httpsConnection) {
            httpsConnection.setSSLSocketFactory(new PinnedAddressSslSocketFactory(
                    (SSLSocketFactory) SSLSocketFactory.getDefault(), pinnedAddress, host, properties.getConnectTimeoutMs()));
        }

        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        connection.setRequestProperty("User-Agent", "Longlian-OA-Webhook/1.0");
        connection.setRequestProperty(HEADER_EVENT, eventType);
        connection.setRequestProperty(HEADER_DELIVERY, deliveryId);
        connection.setRequestProperty(HEADER_TIMESTAMP, Long.toString(timestamp));
        connection.setRequestProperty(HEADER_SIGNATURE, signature);

        byte[] payloadBytes = jsonBody.getBytes(StandardCharsets.UTF_8);
        try (OutputStream out = connection.getOutputStream()) {
            out.write(payloadBytes);
        }

        int statusCode = connection.getResponseCode();
        String snippet = readSnippet(statusCode >= 400 ? connection.getErrorStream() : connection.getInputStream());
        int durationMs = (int) Math.min(Integer.MAX_VALUE, (System.nanoTime() - startNanos) / 1_000_000L);
        return new WebhookHttpResult(statusCode, durationMs, snippet);
    }

    public static String sign(String secret, long timestamp, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String signedPayload = timestamp + "." + body;
            byte[] rawHmac = mac.doFinal(signedPayload.getBytes(StandardCharsets.UTF_8));
            return "sha256=" + HexFormat.of().formatHex(rawHmac);
        } catch (GeneralSecurityException exception) { // skipcq: TCV-001 HmacSHA256 为标准 JDK 算法
            throw new IllegalStateException("Webhook HMAC-SHA256 签名失败", exception); // skipcq: TCV-001
        }
    }

    private static String readSnippet(InputStream stream) throws IOException {
        if (stream == null) {
            return null;
        }
        try (InputStream in = stream) {
            byte[] buffer = in.readNBytes(MAX_RESPONSE_BYTES);
            if (buffer.length == 0) {
                return null;
            }
            String text = new String(buffer, StandardCharsets.UTF_8).trim();
            return text.length() <= SNIPPET_LIMIT ? text : text.substring(0, SNIPPET_LIMIT);
        }
    }

    static final class PinnedAddressSslSocketFactory extends SSLSocketFactory {
        private final SSLSocketFactory delegate;
        private final InetAddress pinnedAddress;
        private final String sniHost;
        private final int connectTimeoutMs;

        PinnedAddressSslSocketFactory(SSLSocketFactory delegate, InetAddress pinnedAddress,
                                      String sniHost, int connectTimeoutMs) {
            this.delegate = delegate;
            this.pinnedAddress = pinnedAddress;
            this.sniHost = sniHost;
            this.connectTimeoutMs = connectTimeoutMs;
        }

        @Override
        public String[] getDefaultCipherSuites() {
            return delegate.getDefaultCipherSuites();
        }

        @Override
        public String[] getSupportedCipherSuites() {
            return delegate.getSupportedCipherSuites();
        }

        @Override
        public Socket createSocket() throws IOException {
            return configureSni((SSLSocket) delegate.createSocket());
        }

        @Override
        public Socket createSocket(Socket s, String host, int port, boolean autoClose) throws IOException {
            return configureSni((SSLSocket) delegate.createSocket(s, sniHost, port, autoClose));
        }

        @Override
        public Socket createSocket(String host, int port) throws IOException {
            return connectPinned(port);
        }

        @Override
        public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
            // 先直连已校验的公网 IP，紧接着在下一行包装为带 SNI 校验的 SSLSocket，防止 DNS Rebinding
            Socket raw = SocketFactory.getDefault().createSocket(); // skipcq: JAVA-S1011
            raw.bind(new InetSocketAddress(localHost, localPort));
            raw.connect(new InetSocketAddress(pinnedAddress, port), connectTimeoutMs);
            return configureSni((SSLSocket) delegate.createSocket(raw, sniHost, port, true));
        }

        @Override
        public Socket createSocket(InetAddress host, int port) throws IOException {
            return connectPinned(port);
        }

        @Override
        public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort) throws IOException {
            return createSocket(sniHost, port, localAddress, localPort);
        }

        private Socket connectPinned(int port) throws IOException {
            // 先直连已校验的公网 IP，紧接着在下一行包装为带 SNI 校验的 SSLSocket，防止 DNS Rebinding
            Socket raw = SocketFactory.getDefault().createSocket(); // skipcq: JAVA-S1011
            raw.connect(new InetSocketAddress(pinnedAddress, port), connectTimeoutMs);
            return configureSni((SSLSocket) delegate.createSocket(raw, sniHost, port, true));
        }

        private SSLSocket configureSni(SSLSocket socket) {
            SSLParameters params = socket.getSSLParameters();
            params.setServerNames(List.of(new SNIHostName(sniHost)));
            params.setEndpointIdentificationAlgorithm("HTTPS");
            socket.setSSLParameters(params);
            return socket;
        }
    }
}
