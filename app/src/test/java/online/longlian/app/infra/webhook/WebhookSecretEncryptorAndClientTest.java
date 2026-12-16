package online.longlian.app.infra.webhook;

import com.sun.net.httpserver.HttpServer;
import online.longlian.app.common.properties.WebhookProperties;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebhookSecretEncryptorAndClientTest {

    @Test
    void shouldGenerateEncryptAndDecryptSecret() {
        WebhookProperties props = new WebhookProperties();
        props.setSecretKey("unit-test-master-key-123");
        WebhookSecretEncryptor encryptor = new WebhookSecretEncryptor(props);

        String secret = encryptor.generateSecret();
        assertThat(secret).startsWith("whsec_");

        String encrypted = encryptor.encrypt(secret);
        assertThat(encrypted).isNotEqualTo(secret);
        assertThat(encryptor.decrypt(encrypted)).isEqualTo(secret);

        assertThatThrownBy(() -> encryptor.decrypt("aW52YWxpZC1jaXBoZXItdG9rZW4="))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> encryptor.decrypt("AAAA"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldRejectDefaultOrWeakMasterKeyInProductionProfile() {
        MockEnvironment prodEnv = new MockEnvironment().withProperty("dummy", "1");
        prodEnv.setActiveProfiles("prod");

        WebhookProperties defaultProps = new WebhookProperties();
        assertThatThrownBy(() -> new WebhookSecretEncryptor(defaultProps, prodEnv))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("longlian.webhook.secret-key");

        WebhookProperties blankProps = new WebhookProperties();
        blankProps.setSecretKey("   ");
        assertThatThrownBy(() -> new WebhookSecretEncryptor(blankProps, prodEnv))
                .isInstanceOf(IllegalStateException.class);

        WebhookProperties shortProps = new WebhookProperties();
        shortProps.setSecretKey("too-short-secret-key");
        assertThatThrownBy(() -> new WebhookSecretEncryptor(shortProps, prodEnv))
                .isInstanceOf(IllegalStateException.class);

        WebhookProperties strongProps = new WebhookProperties();
        strongProps.setSecretKey("prod-strong-webhook-master-key-at-least-32-bytes!");
        WebhookSecretEncryptor prodEncryptor = new WebhookSecretEncryptor(strongProps, prodEnv);
        String ciphertext = prodEncryptor.encrypt("whsec_prod");
        assertThat(prodEncryptor.decrypt(ciphertext)).isEqualTo("whsec_prod");

        MockEnvironment devEnv = new MockEnvironment();
        devEnv.setActiveProfiles("dev");
        assertThat(new WebhookSecretEncryptor(defaultProps, devEnv).generateSecret()).startsWith("whsec_");

        MockEnvironment testEnv = new MockEnvironment();
        testEnv.setActiveProfiles("test");
        assertThat(new WebhookSecretEncryptor(defaultProps, testEnv).generateSecret()).startsWith("whsec_");
        assertThat(new WebhookSecretEncryptor(defaultProps, null).generateSecret()).startsWith("whsec_");
    }

    @Test
    void shouldComputeDeterministicHmacSha256Signature() {
        String sig1 = WebhookDeliveryClient.sign("whsec_test", 1796040900L, "{\"hello\":\"world\"}");
        String sig2 = WebhookDeliveryClient.sign("whsec_test", 1796040900L, "{\"hello\":\"world\"}");
        String sigOther = WebhookDeliveryClient.sign("whsec_test", 1796040901L, "{\"hello\":\"world\"}");

        assertThat(sig1).startsWith("sha256=").hasSize(71);
        assertThat(sig1).isEqualTo(sig2);
        assertThat(sig1).isNotEqualTo(sigOther);
    }

    @Test
    void shouldDeliverSignedPostOverPinnedAddressWithoutSecondDnsLookupAndNotFollowRedirects() throws Exception {
        WebhookProperties props = new WebhookProperties();
        props.setSecretKey("unit-test-master-key-123");
        props.setConnectTimeoutMs(1500);
        props.setReadTimeoutMs(2500);
        WebhookSecretEncryptor encryptor = new WebhookSecretEncryptor(props);
        String encrypted = encryptor.encrypt("whsec_demo");
        Clock fixedClock = Clock.fixed(Instant.ofEpochSecond(1796040900L), ZoneOffset.UTC);
        WebhookDeliveryClient client = new WebhookDeliveryClient(props, encryptor, fixedClock);

        AtomicReference<String> receivedHost = new AtomicReference<>();
        AtomicReference<String> receivedEvent = new AtomicReference<>();
        AtomicReference<String> receivedDelivery = new AtomicReference<>();
        AtomicReference<String> receivedTimestamp = new AtomicReference<>();
        AtomicReference<String> receivedSignature = new AtomicReference<>();
        AtomicReference<String> receivedBody = new AtomicReference<>();

        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/ok", exchange -> {
            receivedHost.set(exchange.getRequestHeaders().getFirst("Host"));
            receivedEvent.set(exchange.getRequestHeaders().getFirst(WebhookDeliveryClient.HEADER_EVENT));
            receivedDelivery.set(exchange.getRequestHeaders().getFirst(WebhookDeliveryClient.HEADER_DELIVERY));
            receivedTimestamp.set(exchange.getRequestHeaders().getFirst(WebhookDeliveryClient.HEADER_TIMESTAMP));
            receivedSignature.set(exchange.getRequestHeaders().getFirst(WebhookDeliveryClient.HEADER_SIGNATURE));
            receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] resp = " {\"ok\":true} ".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        server.createContext("/err", exchange -> {
            byte[] resp = "x".repeat(700).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(502, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        server.createContext("/empty", exchange -> {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.createContext("/redirect", exchange -> {
            exchange.getResponseHeaders().add("Location", "http://127.0.0.1:" + server.getAddress().getPort() + "/ok");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            // 使用不可解析域名 rebind.invalid，验证投递严格使用 pinnedAddresses 而不发起二次 DNS 查询
            WebhookHttpResult okResult = client.executePinned(
                    URI.create("http://rebind.invalid:" + port + "/ok"),
                    List.of(InetAddress.getLoopbackAddress()),
                    encrypted, "project.created", "dlv_1", "{\"event\":\"test\"}");

            assertThat(okResult.statusCode()).isEqualTo(200);
            assertThat(okResult.responseSnippet()).isEqualTo("{\"ok\":true}");
            assertThat(receivedHost.get()).isEqualTo("rebind.invalid:" + port);
            assertThat(receivedEvent.get()).isEqualTo("project.created");
            assertThat(receivedDelivery.get()).isEqualTo("dlv_1");
            assertThat(receivedTimestamp.get()).isEqualTo("1796040900");
            assertThat(receivedSignature.get()).isEqualTo(
                    WebhookDeliveryClient.sign("whsec_demo", 1796040900L, "{\"event\":\"test\"}"));
            assertThat(receivedBody.get()).isEqualTo("{\"event\":\"test\"}");

            WebhookHttpResult errResult = client.executePinned(
                    URI.create("http://rebind.invalid:" + port + "/err"),
                    List.of(InetAddress.getLoopbackAddress()),
                    encrypted, "project.created", "dlv_2", "{}");
            assertThat(errResult.statusCode()).isEqualTo(502);
            assertThat(errResult.responseSnippet()).hasSize(500);

            WebhookHttpResult emptyResult = client.executePinned(
                    URI.create("http://rebind.invalid:" + port + "/empty"),
                    List.of(InetAddress.getLoopbackAddress()),
                    encrypted, "project.created", "dlv_3", "{}");
            assertThat(emptyResult.statusCode()).isEqualTo(204);
            assertThat(emptyResult.responseSnippet()).isNull();

            WebhookHttpResult redirectResult = client.executePinned(
                    URI.create("http://rebind.invalid:" + port + "/redirect"),
                    List.of(InetAddress.getLoopbackAddress()),
                    encrypted, "project.created", "dlv_4", "{}");
            assertThat(redirectResult.statusCode()).isEqualTo(302);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void shouldDelegateSendThroughCustomExecutorAndEnforceReadSnippetDeadline() throws Exception {
        WebhookProperties props = new WebhookProperties();
        props.setSecretKey("unit-test-master-key-123");
        WebhookSecretEncryptor encryptor = new WebhookSecretEncryptor(props);
        String encrypted = encryptor.encrypt("whsec_demo");
        Clock fixedClock = Clock.fixed(Instant.ofEpochSecond(1796040900L), ZoneOffset.UTC);

        WebhookDeliveryClient sendClient = new WebhookDeliveryClient(
                props, encryptor, fixedClock,
                (uri, addrs, secret, event, deliveryId, body) -> new WebhookHttpResult(200, 5, "ok"));

        assertThat(sendClient.send("https://8.8.8.8/hook", encrypted, "project.created", "dlv_1", "{}").statusCode())
                .isEqualTo(200);
        assertThat(sendClient.send("http://8.8.8.8:8080/hook", encrypted, "webhook.ping", "ping_1", "{}", true).statusCode())
                .isEqualTo(200);

        assertThat(WebhookDeliveryClient.readSnippet(null, System.nanoTime() + 1_000_000_000L)).isNull();
        assertThat(WebhookDeliveryClient.readSnippet(new ByteArrayInputStream(new byte[0]), System.nanoTime() + 1_000_000_000L)).isNull();
        assertThatThrownBy(() -> WebhookDeliveryClient.readSnippet(
                new ByteArrayInputStream("slow".getBytes(StandardCharsets.UTF_8)),
                System.nanoTime() - 1L))
                .isInstanceOf(SocketTimeoutException.class);
    }
}
