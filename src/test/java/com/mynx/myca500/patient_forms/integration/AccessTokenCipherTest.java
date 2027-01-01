package com.mynx.myca500.patient_forms.integration;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccessTokenCipherTest {

    static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);
    AccessTokenCipher cipher = new AccessTokenCipher(new IntegrationsProperties(KEY));

    @Test
    void roundTripsAndNeverStoresPlainText() {
        String stored = cipher.encrypt("secret-access-token");

        assertThat(stored).startsWith("v1:").doesNotContain("secret-access-token");
        assertThat(cipher.decrypt(stored)).isEqualTo("secret-access-token");
    }

    @Test
    void sameTokenEncryptsDifferentlyEachTime() {
        assertThat(cipher.encrypt("t")).isNotEqualTo(cipher.encrypt("t"));
    }

    @Test
    void tamperedCiphertextIsRefused() {
        String stored = cipher.encrypt("token");
        byte[] raw = Base64.getDecoder().decode(stored.substring(3));
        raw[raw.length - 1] ^= 1;
        String tampered = "v1:" + Base64.getEncoder().encodeToString(raw);

        assertThatThrownBy(() -> cipher.decrypt(tampered)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void otherKeyCannotDecrypt() {
        byte[] other = new byte[32];
        other[0] = 1;
        AccessTokenCipher second = new AccessTokenCipher(
                new IntegrationsProperties(Base64.getEncoder().encodeToString(other)));

        assertThatThrownBy(() -> second.decrypt(cipher.encrypt("token"))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void wrongKeyLengthFailsAtStartup() {
        assertThatThrownBy(() -> new AccessTokenCipher(
                new IntegrationsProperties(Base64.getEncoder().encodeToString(new byte[16]))))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new AccessTokenCipher(new IntegrationsProperties("not base64!")))
                .isInstanceOf(IllegalStateException.class);
    }
}
