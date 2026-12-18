package online.longlian.app.infra.webhook;

import online.longlian.app.common.properties.WebhookProperties;
import org.apache.http.HttpEntity;
import org.apache.http.client.config.RequestConfig;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.config.Registry;
import org.apache.http.config.RegistryBuilder;
import org.apache.http.conn.DnsResolver;
import org.apache.http.conn.socket.ConnectionSocketFactory;
import org.apache.http.conn.socket.PlainConnectionSocketFactory;
import org.apache.http.conn.ssl.DefaultHostnameVerifier;
import org.apache.http.conn.ssl.SSLConnectionSocketFactory;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.StringEntity;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClients;
import org.apache.http.impl.conn.BasicHttpClientConnectionManager;
import org.apache.http.ssl.SSLContexts;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Webhook HTTP 投递客户端：内置 HTTP/HTTPS 统一 SSRF DNS Pinning、禁止重定向与代理、总耗时超时截断及 HMAC-SHA256 签名。
 */
@Component
public class WebhookDeliveryClient {

    public static final String HEADER_EVENT = "X-Longlian-Event";
    public static final String HEADER_DELIVERY = "X-Longlian-Delivery";
    public static final String HEADER_TIMESTAMP = "X-Longlian-Timestamp";
    public static final String HEADER_SIGNATURE = "X-Longlian-Signature";

    private static final int MAX_RESPONSE_BYTES = 4096;
    private static final int SNIPPET_LIMIT = 500;
    private static final int READ_CHUNK_SIZE = 1024;

    private final WebhookProperties properties;
    private final WebhookSecretEncryptor secretEncryptor;
    private final Clock clock;
    private final RequestExecutor requestExecutor;

    @FunctionalInterface
    interface RequestExecutor {
        WebhookHttpResult execute(URI uri, List<InetAddress> pinnedAddresses,
                                  String secretEncrypted, String eventType,
                                  String deliveryId, String jsonBody) throws IOException;
    }

    @Autowired
    public WebhookDeliveryClient(WebhookProperties properties, WebhookSecretEncryptor secretEncryptor, Clock clock) {
        this.properties = properties;
        this.secretEncryptor = secretEncryptor;
        this.clock = clock;
        this.requestExecutor = this::executePinned;
    }

    WebhookDeliveryClient(WebhookProperties properties, WebhookSecretEncryptor secretEncryptor,
                          Clock clock, RequestExecutor requestExecutor) {
        this.properties = properties;
        this.secretEncryptor = secretEncryptor;
        this.clock = clock;
        this.requestExecutor = requestExecutor;
    }

    public WebhookHttpResult send(String targetUrl, String secretEncrypted,
                                  String eventType, String deliveryId, String jsonBody) throws IOException {
        return send(targetUrl, secretEncrypted, eventType, deliveryId, jsonBody, false);
    }

    public WebhookHttpResult send(String targetUrl, String secretEncrypted,
                                  String eventType, String deliveryId, String jsonBody,
                                  boolean allowHttp) throws IOException {
        URI uri = WebhookUrlValidator.validateConfiguredUrl(targetUrl, allowHttp);
        List<InetAddress> addresses = WebhookUrlValidator.resolveAndValidatePublicAddresses(uri.getHost());
        return requestExecutor.execute(uri, addresses, secretEncrypted, eventType, deliveryId, jsonBody);
    }

    WebhookHttpResult executePinned(URI uri, List<InetAddress> pinnedAddresses,
                                    String secretEncrypted, String eventType,
                                    String deliveryId, String jsonBody) throws IOException {
        String secret = secretEncryptor.decrypt(secretEncrypted);
        long timestamp = clock.instant().getEpochSecond();
        String signature = sign(secret, timestamp, jsonBody);

        int connectTimeoutMs = Math.max(100, properties.getConnectTimeoutMs());
        int readTimeoutMs = Math.max(100, properties.getReadTimeoutMs());
        long totalTimeoutNanos = TimeUnit.MILLISECONDS.toNanos((long) connectTimeoutMs + readTimeoutMs);
        long startNanos = System.nanoTime();
        long deadlineNanos = startNanos + totalTimeoutNanos;

        InetAddress[] pinnedArray = pinnedAddresses.toArray(new InetAddress[0]);
        DnsResolver pinnedResolver = ignoredHost -> pinnedArray;
        Registry<ConnectionSocketFactory> socketFactoryRegistry = RegistryBuilder.<ConnectionSocketFactory>create()
                .register("http", PlainConnectionSocketFactory.getSocketFactory())
                .register("https", new SSLConnectionSocketFactory(
                        SSLContexts.createDefault(), new DefaultHostnameVerifier()))
                .build();

        RequestConfig requestConfig = RequestConfig.custom()
                .setConnectTimeout(connectTimeoutMs)
                .setConnectionRequestTimeout(connectTimeoutMs)
                .setSocketTimeout(readTimeoutMs)
                .setRedirectsEnabled(false)
                .build();

        try (BasicHttpClientConnectionManager connectionManager =
                     new BasicHttpClientConnectionManager(socketFactoryRegistry, null, null, pinnedResolver);
             CloseableHttpClient httpClient = HttpClients.custom()
                     .setConnectionManager(connectionManager)
                     .setDefaultRequestConfig(requestConfig)
                     .disableRedirectHandling()
                     .disableAutomaticRetries()
                     .disableCookieManagement()
                     .build()) {
            HttpPost post = new HttpPost(uri);
            post.setHeader("User-Agent", "Longlian-OA-Webhook/1.0");
            post.setHeader(HEADER_EVENT, eventType);
            post.setHeader(HEADER_DELIVERY, deliveryId);
            post.setHeader(HEADER_TIMESTAMP, Long.toString(timestamp));
            post.setHeader(HEADER_SIGNATURE, signature);
            post.setEntity(new StringEntity(jsonBody, ContentType.create("application/json", StandardCharsets.UTF_8)));

            try (CloseableHttpResponse response = httpClient.execute(post)) {
                int statusCode = response.getStatusLine().getStatusCode();
                HttpEntity entity = response.getEntity();
                String snippet = entity == null ? null : readSnippet(entity.getContent(), deadlineNanos);
                int durationMs = (int) Math.min(Integer.MAX_VALUE, (System.nanoTime() - startNanos) / 1_000_000L);
                return new WebhookHttpResult(statusCode, durationMs, snippet);
            }
        }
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

    static String readSnippet(InputStream stream, long deadlineNanos) throws IOException {
        if (stream == null) {
            return null;
        }
        try (InputStream in = stream) {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[READ_CHUNK_SIZE];
            int remaining = MAX_RESPONSE_BYTES;
            while (remaining > 0) {
                if (System.nanoTime() > deadlineNanos) {
                    throw new SocketTimeoutException("Webhook 响应读取超过总耗时上限");
                }
                int read = in.read(chunk, 0, Math.min(chunk.length, remaining));
                if (read == -1) {
                    break;
                }
                buffer.write(chunk, 0, read);
                remaining -= read;
            }
            if (buffer.size() == 0) {
                return null;
            }
            String text = buffer.toString(StandardCharsets.UTF_8).trim();
            return text.length() <= SNIPPET_LIMIT ? text : text.substring(0, SNIPPET_LIMIT);
        }
    }
}
