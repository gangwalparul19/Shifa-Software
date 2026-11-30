package com.shifa.oms.auth;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MfaSecretCryptoTest {

    private static final String KEY = "test-mfa-key-that-is-at-least-32-bytes-long";

    @Test
    void roundTripUsesAuthenticatedRandomCiphertext() {
        MfaSecretCrypto crypto = new MfaSecretCrypto(KEY);
        String first = crypto.encrypt("JBSWY3DPEHPK3PXP");
        String second = crypto.encrypt("JBSWY3DPEHPK3PXP");

        assertThat(first).isNotEqualTo(second);
        assertThat(crypto.decrypt(first)).isEqualTo("JBSWY3DPEHPK3PXP");
        assertThat(crypto.decrypt(second)).isEqualTo("JBSWY3DPEHPK3PXP");
        assertThat(first).doesNotContain("JBSWY3DPEHPK3PXP");
    }

    @Test
    void wrongKeyAndTamperingFailClosed() {
        MfaSecretCrypto crypto = new MfaSecretCrypto(KEY);
        String encrypted = crypto.encrypt("JBSWY3DPEHPK3PXP");

        assertThatThrownBy(() -> new MfaSecretCrypto("different-key-that-is-also-long-enough").decrypt(encrypted))
                .isInstanceOf(IllegalStateException.class);
        // Change a character inside the ciphertext proper. The very last character is NOT safe to flip:
        // for this payload size it is Base64 padding (only its top bits are data), so swapping 'A' for 'B'
        // left the decoded bytes unchanged about 1 run in 16 and the test failed for no real reason.
        int at = encrypted.length() - 5;
        String tampered = encrypted.substring(0, at)
                + (encrypted.charAt(at) == 'A' ? "B" : "A")
                + encrypted.substring(at + 1);
        assertThatThrownBy(() -> crypto.decrypt(tampered)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void missingKeyCannotEncryptOrDecrypt() {
        MfaSecretCrypto crypto = new MfaSecretCrypto("");
        assertThatThrownBy(() -> crypto.encrypt("secret")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> crypto.decrypt("v1.a.b")).isInstanceOf(IllegalStateException.class);
    }
}
