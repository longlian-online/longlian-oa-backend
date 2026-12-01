package online.longlian.app.infra.webhook;

import online.longlian.app.common.properties.WebhookProperties;
import org.junit.jupiter.api.Test;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
    void shouldComputeDeterministicHmacSha256Signature() {
        String sig1 = WebhookDeliveryClient.sign("whsec_test", 1796040900L, "{\"hello\":\"world\"}");
        String sig2 = WebhookDeliveryClient.sign("whsec_test", 1796040900L, "{\"hello\":\"world\"}");
        String sigOther = WebhookDeliveryClient.sign("whsec_test", 1796040901L, "{\"hello\":\"world\"}");

        assertThat(sig1).startsWith("sha256=").hasSize(71);
        assertThat(sig1).isEqualTo(sig2);
        assertThat(sig1).isNotEqualTo(sigOther);
    }

    @Test
    void shouldSendSignedPostRequestAndReadResponseSnippets() throws Exception {
        WebhookProperties props = new WebhookProperties();
        props.setSecretKey("unit-test-master-key-123");
        props.setConnectTimeoutMs(1500);
        props.setReadTimeoutMs(2500);
        WebhookSecretEncryptor encryptor = new WebhookSecretEncryptor(props);
        String encrypted = encryptor.encrypt("whsec_demo");
        Clock fixedClock = Clock.fixed(Instant.ofEpochSecond(1796040900L), ZoneOffset.UTC);
        WebhookDeliveryClient client = new WebhookDeliveryClient(props, encryptor, fixedClock);

        HttpsURLConnection okConn = mock(HttpsURLConnection.class);
        ByteArrayOutputStream sentBody = new ByteArrayOutputStream();
        when(okConn.getOutputStream()).thenReturn(sentBody);
        when(okConn.getResponseCode()).thenReturn(200);
        when(okConn.getInputStream()).thenReturn(new ByteArrayInputStream(" {\"ok\":true} ".getBytes(StandardCharsets.UTF_8)));

        WebhookHttpResult okResult = client.sendToConnection(
                okConn,
                InetAddress.getByName("93.184.216.34"),
                "hooks.example.com",
                encrypted,
                "project.created",
                "dlv_1",
                "{\"event\":\"test\"}");

        assertThat(okResult.statusCode()).isEqualTo(200);
        assertThat(okResult.responseSnippet()).isEqualTo("{\"ok\":true}");
        assertThat(sentBody.toString(StandardCharsets.UTF_8)).isEqualTo("{\"event\":\"test\"}");
        verify(okConn).setInstanceFollowRedirects(false);
        verify(okConn).setRequestProperty(WebhookDeliveryClient.HEADER_EVENT, "project.created");
        verify(okConn).setRequestProperty(WebhookDeliveryClient.HEADER_DELIVERY, "dlv_1");
        verify(okConn).setRequestProperty(WebhookDeliveryClient.HEADER_TIMESTAMP, "1796040900");
        verify(okConn).setRequestProperty(
                WebhookDeliveryClient.HEADER_SIGNATURE,
                WebhookDeliveryClient.sign("whsec_demo", 1796040900L, "{\"event\":\"test\"}"));

        HttpsURLConnection errConn = mock(HttpsURLConnection.class);
        when(errConn.getOutputStream()).thenReturn(new ByteArrayOutputStream());
        when(errConn.getResponseCode()).thenReturn(502);
        when(errConn.getErrorStream()).thenReturn(new ByteArrayInputStream("x".repeat(700).getBytes(StandardCharsets.UTF_8)));

        WebhookHttpResult errResult = client.sendToConnection(
                errConn, InetAddress.getByName("93.184.216.34"), "hooks.example.com",
                encrypted, "project.created", "dlv_2", "{}");
        assertThat(errResult.statusCode()).isEqualTo(502);
        assertThat(errResult.responseSnippet()).hasSize(500);

        HttpsURLConnection emptyConn = mock(HttpsURLConnection.class);
        when(emptyConn.getOutputStream()).thenReturn(new ByteArrayOutputStream());
        when(emptyConn.getResponseCode()).thenReturn(204);
        when(emptyConn.getInputStream()).thenReturn(null);

        WebhookDeliveryClient sendClient = new WebhookDeliveryClient(props, encryptor, fixedClock, uri -> emptyConn);
        WebhookHttpResult emptyResult = sendClient.send(
                "https://8.8.8.8/hook",
                encrypted, "project.created", "dlv_3", "{}");
        assertThat(emptyResult.responseSnippet()).isNull();

        WebhookProperties insecureProps = new WebhookProperties();
        insecureProps.setSecretKey("unit-test-master-key-123");
        insecureProps.setAllowInsecureLocal(true);
        HttpURLConnection httpConn = mock(HttpURLConnection.class);
        when(httpConn.getOutputStream()).thenReturn(new ByteArrayOutputStream());
        when(httpConn.getResponseCode()).thenReturn(200);
        when(httpConn.getInputStream()).thenReturn(new ByteArrayInputStream("ok".getBytes(StandardCharsets.UTF_8)));
        WebhookDeliveryClient httpClient = new WebhookDeliveryClient(insecureProps, encryptor, fixedClock, uri -> httpConn);
        WebhookHttpResult httpResult = httpClient.send(
                "http://127.0.0.1:19999/hook",
                encrypted, "webhook.ping", "ping_1", "{}");
        assertThat(httpResult.statusCode()).isEqualTo(200);
        assertThat(httpResult.responseSnippet()).isEqualTo("ok");
    }

    @Test
    void shouldPinAddressAndConfigureSniOnSslSocketFactory() throws IOException {
        SSLSocketFactory delegate = mock(SSLSocketFactory.class);
        SSLSocket sslSocket = mock(SSLSocket.class);
        when(delegate.getDefaultCipherSuites()).thenReturn(new String[]{"TLS_AES_128_GCM_SHA256"});
        when(delegate.getSupportedCipherSuites()).thenReturn(new String[]{"TLS_AES_256_GCM_SHA384"});
        when(sslSocket.getSSLParameters()).thenReturn(new SSLParameters());
        when(delegate.createSocket()).thenReturn(sslSocket);
        when(delegate.createSocket(any(Socket.class), anyString(), anyInt(), anyBoolean())).thenReturn(sslSocket);

        try (ServerSocket server = new ServerSocket(0, 16, InetAddress.getLoopbackAddress())) {
            int port = server.getLocalPort();
            WebhookDeliveryClient.PinnedAddressSslSocketFactory factory =
                    new WebhookDeliveryClient.PinnedAddressSslSocketFactory(
                            delegate, InetAddress.getLoopbackAddress(), "hooks.example.com", 1000);

            assertThat(factory.getDefaultCipherSuites()).containsExactly("TLS_AES_128_GCM_SHA256");
            assertThat(factory.getSupportedCipherSuites()).containsExactly("TLS_AES_256_GCM_SHA384");
            assertThat(factory.createSocket()).isSameAs(sslSocket);
            assertThat(factory.createSocket(new Socket(), "ignored.example", port, true)).isSameAs(sslSocket);
            assertThat(factory.createSocket("ignored.example", port)).isSameAs(sslSocket);
            assertThat(factory.createSocket(InetAddress.getLoopbackAddress(), port)).isSameAs(sslSocket);
            assertThat(factory.createSocket("ignored.example", port, InetAddress.getLoopbackAddress(), 0))
                    .isSameAs(sslSocket);
            assertThat(factory.createSocket(InetAddress.getLoopbackAddress(), port, InetAddress.getLoopbackAddress(), 0))
                    .isSameAs(sslSocket);

            SSLParameters configured = sslSocket.getSSLParameters();
            assertThat(configured.getEndpointIdentificationAlgorithm()).isEqualTo("HTTPS");
            assertThat(configured.getServerNames()).containsExactly(new SNIHostName("hooks.example.com"));
        }
    }
}
