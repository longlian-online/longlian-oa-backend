package online.longlian.app.infra.webhook;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebhookUrlValidatorTest {

    @Test
    void shouldAcceptValidHttps443Url() {
        assertThat(WebhookUrlValidator.validateConfiguredUrl("https://bot.example.com/webhook").toString())
                .isEqualTo("https://bot.example.com/webhook");
        assertThat(WebhookUrlValidator.validateConfiguredUrl("https://bot.example.com:443/hook").getHost())
                .isEqualTo("bot.example.com");
    }

    @Test
    void shouldRejectInsecureOrForbiddenUrls() {
        assertThatThrownBy(() -> WebhookUrlValidator.validateConfiguredUrl(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WebhookUrlValidator.validateConfiguredUrl("https://exa mple.com/hook"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WebhookUrlValidator.validateConfiguredUrl("https:///hook"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WebhookUrlValidator.validateConfiguredUrl("http://bot.example.com/hook"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WebhookUrlValidator.validateConfiguredUrl("https://bot.example.com:8443/hook"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WebhookUrlValidator.validateConfiguredUrl("https://user:pass@bot.example.com/hook"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WebhookUrlValidator.validateConfiguredUrl("https://localhost/hook"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WebhookUrlValidator.validateConfiguredUrl("https://service.internal/hook"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldBlockLoopbackPrivateMetadataAndCgnatAddresses() throws Exception {
        assertThat(WebhookUrlValidator.isForbiddenAddress(InetAddress.getByName("127.0.0.1"))).isTrue();
        assertThat(WebhookUrlValidator.isForbiddenAddress(InetAddress.getByName("0.0.0.0"))).isTrue();
        assertThat(WebhookUrlValidator.isForbiddenAddress(InetAddress.getByName("0.1.2.3"))).isTrue();
        assertThat(WebhookUrlValidator.isForbiddenAddress(InetAddress.getByName("10.0.0.1"))).isTrue();
        assertThat(WebhookUrlValidator.isForbiddenAddress(InetAddress.getByName("172.16.0.1"))).isTrue();
        assertThat(WebhookUrlValidator.isForbiddenAddress(InetAddress.getByName("192.168.1.1"))).isTrue();
        assertThat(WebhookUrlValidator.isForbiddenAddress(InetAddress.getByName("169.254.169.254"))).isTrue();
        assertThat(WebhookUrlValidator.isForbiddenAddress(InetAddress.getByName("100.64.0.1"))).isTrue();
        assertThat(WebhookUrlValidator.isForbiddenAddress(InetAddress.getByName("192.0.2.1"))).isTrue();
        assertThat(WebhookUrlValidator.isForbiddenAddress(InetAddress.getByName("198.18.0.1"))).isTrue();
        assertThat(WebhookUrlValidator.isForbiddenAddress(InetAddress.getByName("224.0.0.1"))).isTrue();
        assertThat(WebhookUrlValidator.isForbiddenAddress(InetAddress.getByName("240.0.0.1"))).isTrue();
        assertThat(WebhookUrlValidator.isForbiddenAddress(InetAddress.getByName("::1"))).isTrue();
        assertThat(WebhookUrlValidator.isForbiddenAddress(InetAddress.getByName("fc00::1"))).isTrue();
        assertThat(WebhookUrlValidator.isForbiddenAddress(InetAddress.getByName("fe80::1"))).isTrue();

        assertThat(WebhookUrlValidator.isForbiddenAddress(InetAddress.getByName("8.8.8.8"))).isFalse();
        assertThat(WebhookUrlValidator.isForbiddenAddress(InetAddress.getByName("1.1.1.1"))).isFalse();
        assertThat(WebhookUrlValidator.isForbiddenAddress(InetAddress.getByName("2606:4700:4700::1111"))).isFalse();

        assertThatThrownBy(() -> WebhookUrlValidator.resolveAndValidatePublicAddresses("127.0.0.1"))
                .isInstanceOf(SecurityException.class);
        assertThat(WebhookUrlValidator.resolveAndValidatePublicAddresses("8.8.8.8"))
                .hasSize(1);
    }

    @Test
    void shouldAllowHttpCustomPortAndLoopbackOnlyWhenInsecureLocalEnabled() throws Exception {
        assertThat(WebhookUrlValidator.validateConfiguredUrl("http://127.0.0.1:19999/hook", true).toString())
                .isEqualTo("http://127.0.0.1:19999/hook");
        assertThat(WebhookUrlValidator.validateConfiguredUrl("http://localhost:8080/hook", true).getHost())
                .isEqualTo("localhost");
        assertThatThrownBy(() -> WebhookUrlValidator.validateConfiguredUrl("ftp://127.0.0.1/hook", true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(WebhookUrlValidator.resolveAndValidatePublicAddresses("127.0.0.1", true))
                .hasSize(1);
    }
}
