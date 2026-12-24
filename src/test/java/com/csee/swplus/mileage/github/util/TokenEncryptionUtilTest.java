package com.csee.swplus.mileage.github.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

class TokenEncryptionUtilTest {

    private static final String KEY = "dummy-encryption-key-for-tests";
    private static final String PLAINTEXT = "dummy-github-token-값";

    @Test
    @DisplayName("decrypt returns the original text for a value produced by encrypt")
    void roundTrip() {
        String encrypted = TokenEncryptionUtil.encrypt(PLAINTEXT, KEY);

        assertThat(encrypted).isNotNull().doesNotContain(PLAINTEXT);
        assertThat(TokenEncryptionUtil.decrypt(encrypted, KEY)).isEqualTo(PLAINTEXT);
    }

    @Test
    @DisplayName("the same text encrypts differently each time because the IV is random")
    void usesFreshIvPerEncryption() {
        String first = TokenEncryptionUtil.encrypt(PLAINTEXT, KEY);
        String second = TokenEncryptionUtil.encrypt(PLAINTEXT, KEY);

        assertThat(ivOf(first)).hasSize(12).isNotEqualTo(ivOf(second));
        assertThat(first).isNotEqualTo(second);
    }

    @Test
    @DisplayName("flipping one bit anywhere in the ciphertext or GCM tag makes decryption fail")
    void rejectsTamperedCiphertext() {
        String encrypted = TokenEncryptionUtil.encrypt(PLAINTEXT, KEY);
        byte[] iv = ivOf(encrypted);
        byte[] ciphertext = ciphertextOf(encrypted);

        for (int i = 0; i < ciphertext.length; i++) {
            byte[] tampered = ciphertext.clone();
            tampered[i] ^= 1;
            assertThat(TokenEncryptionUtil.decrypt(join(iv, tampered), KEY))
                    .as("bit flipped in byte %d", i)
                    .isNull();
        }
    }

    @Test
    @DisplayName("a changed IV makes decryption fail")
    void rejectsTamperedIv() {
        String encrypted = TokenEncryptionUtil.encrypt(PLAINTEXT, KEY);
        byte[] iv = ivOf(encrypted);
        iv[0] ^= 1;

        assertThat(TokenEncryptionUtil.decrypt(join(iv, ciphertextOf(encrypted)), KEY)).isNull();
    }

    @Test
    @DisplayName("a different key cannot decrypt the value")
    void rejectsWrongKey() {
        String encrypted = TokenEncryptionUtil.encrypt(PLAINTEXT, KEY);

        assertThat(TokenEncryptionUtil.decrypt(encrypted, "another-dummy-key")).isNull();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"no-delimiter", ":missing-iv", "not base64!:not base64!"})
    @DisplayName("malformed stored values decrypt to null")
    void rejectsMalformedInput(String stored) {
        assertThat(TokenEncryptionUtil.decrypt(stored, KEY)).isNull();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @DisplayName("without a key nothing is encrypted or decrypted")
    void requiresKey(String missingKey) {
        String encrypted = TokenEncryptionUtil.encrypt(PLAINTEXT, KEY);

        assertThat(TokenEncryptionUtil.encrypt(PLAINTEXT, missingKey)).isNull();
        assertThat(TokenEncryptionUtil.decrypt(encrypted, missingKey)).isNull();
    }

    private static byte[] ivOf(String encrypted) {
        return Base64.getDecoder().decode(encrypted.split(":")[0]);
    }

    private static byte[] ciphertextOf(String encrypted) {
        return Base64.getDecoder().decode(encrypted.split(":")[1]);
    }

    private static String join(byte[] iv, byte[] ciphertext) {
        Base64.Encoder encoder = Base64.getEncoder();
        return encoder.encodeToString(iv) + ":" + encoder.encodeToString(ciphertext);
    }
}
