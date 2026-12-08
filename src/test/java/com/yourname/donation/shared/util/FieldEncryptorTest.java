package com.yourname.donation.shared.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FieldEncryptorTest {

    private final FieldEncryptor encryptor = new FieldEncryptor("khoa-ma-hoa-thu-nghiem-0123456789", "");

    @Test
    void roundTrip_returnsTheOriginalText_includingVietnamese() {
        String plain = "Vietcombank 0123456789 - Nguyễn Văn A";
        assertThat(encryptor.decrypt(encryptor.encrypt(plain))).isEqualTo(plain);
    }

    @Test
    void encryptingTheSameTextTwice_givesDifferentCiphertexts_andNeverContainsThePlainText() {
        String a = encryptor.encrypt("0123456789");
        String b = encryptor.encrypt("0123456789");
        assertThat(a).isNotEqualTo(b).doesNotContain("0123456789");
    }

    @Test
    void tamperedCiphertext_orWrongKey_isRejected() {
        String encrypted = encryptor.encrypt("bí mật");
        byte[] raw = java.util.Base64.getDecoder().decode(encrypted);
        raw[raw.length / 2] ^= 0x01;                       // lật đúng một bit ở giữa dữ liệu (không đụng vào bit đệm của base64)
        String tampered = java.util.Base64.getEncoder().encodeToString(raw);

        assertThatThrownBy(() -> encryptor.decrypt(tampered)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new FieldEncryptor("mot-khoa-khac-hoan-toan-9876543210", "").decrypt(encrypted))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void nullStaysNull_andMissingKeyFailsFast() {
        assertThat(encryptor.encrypt(null)).isNull();
        assertThat(encryptor.decrypt(null)).isNull();
        assertThatThrownBy(() -> new FieldEncryptor("", "")).isInstanceOf(IllegalStateException.class);
    }
}
