package online.longlian.app.infra.webhook;

import online.longlian.app.common.properties.WebhookProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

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
}
