package online.longlian.app.infra.mfa;

import online.longlian.app.common.properties.MfaProperties;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.OptionalLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MfaCryptoAndTotpTest {

    @Test
    void shouldMatchRfc6238Sha1TestVectorsAndDriftWindow() {
        TotpVerifier verifier = new TotpVerifier();
        // RFC 6238 ASCII secret: "12345678901234567890" -> Base32: GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ
        String base32Secret = TotpVerifier.encodeBase32("12345678901234567890".getBytes(StandardCharsets.US_ASCII));
        assertThat(base32Secret).isEqualTo("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");

        // RFC 6238 T=59s (step=1): 8-digit 94287082 -> 6-digit 287082
        assertThat(verifier.generateCode(base32Secret, 59L)).isEqualTo("287082");
        // Current step and +/-1 drift accepted
        assertThat(verifier.verify(base32Secret, "287082", 59L)).isEqualTo(OptionalLong.of(1L));
        assertThat(verifier.verify(base32Secret, "287082", 89L)).isEqualTo(OptionalLong.of(1L));
        assertThat(verifier.verify(base32Secret, "287082", 29L)).isEqualTo(OptionalLong.of(1L));
        // +/-2 drift rejected
        assertThat(verifier.verify(base32Secret, "287082", 120L)).isEmpty();
        assertThat(verifier.verify(base32Secret, "abcdef", 59L)).isEmpty();
        assertThat(verifier.verify(base32Secret, "12345", 59L)).isEmpty();
        assertThat(verifier.verify(null, "287082", 59L)).isEmpty();
        assertThat(verifier.verify(base32Secret, null, 59L)).isEmpty();
    }

    @Test
    void shouldBuildOtpAuthUriWithEscapedIssuerAndAccount() {
        TotpVerifier verifier = new TotpVerifier();
        String secret = verifier.generateSecret();
        assertThat(secret).hasSize(32);

        String uri = verifier.buildOtpAuthUri("白箱", "alice", secret);
        assertThat(uri).startsWith("otpauth://totp/");
        assertThat(uri).contains("secret=" + secret);
        assertThat(uri).contains("digits=6");
        assertThat(uri).contains("period=30");
    }

    @Test
    void shouldEncryptAndDecryptSecretWithRandomIv() {
        MfaProperties props = new MfaProperties();
        props.setSecretKey("test-mfa-master-key-for-unit-test");
        MfaSecretEncryptor encryptor = new MfaSecretEncryptor(props);

        String c1 = encryptor.encrypt("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");
        String c2 = encryptor.encrypt("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");
        assertThat(c1).isNotEqualTo(c2);
        assertThat(encryptor.decrypt(c1)).isEqualTo("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");
        assertThat(encryptor.decrypt(c2)).isEqualTo("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ");

        assertThatThrownBy(() -> encryptor.decrypt("invalid-base64!!!"))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> encryptor.decrypt(c1.substring(0, c1.length() - 2) + "AA"))
                .isInstanceOf(IllegalStateException.class);

        MfaProperties blankProps = new MfaProperties();
        blankProps.setSecretKey("   ");
        assertThatThrownBy(() -> new MfaSecretEncryptor(blankProps))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldGenerateAndMatchRecoveryCodesWithNormalization() {
        RecoveryCodeGenerator generator = new RecoveryCodeGenerator();
        List<String> codes = generator.generateCodes(8);
        assertThat(codes).hasSize(8).doesNotHaveDuplicates();
        for (String code : codes) {
            assertThat(code).matches("[A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4}");
        }

        String sample = codes.get(0);
        String hash = generator.hash(sample);
        assertThat(generator.matches(sample, hash)).isTrue();
        assertThat(generator.matches("  " + sample.toLowerCase().replace("-", " ") + " ", hash)).isTrue();
        assertThat(generator.matches("AAAA-BBBB", hash)).isFalse();
        assertThat(generator.matches("ABCD", hash)).isFalse();
        assertThat(generator.matches(sample, "invalid-hash")).isFalse();
        assertThat(generator.matches(sample, "v1:nocolon")).isFalse();
        assertThat(generator.matches(sample, "v1::digest")).isFalse();
        assertThat(generator.matches(sample, "v1:salt:")).isFalse();
        assertThat(generator.normalize(null)).isEmpty();
    }
}
