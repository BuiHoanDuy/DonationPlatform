package com.yourname.donation.identity.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordPolicyTest {

    @ParameterizedTest
    @ValueSource(strings = {"abcdefg1", "Passw0rd", "matkhau123", "Mật-khẩu-1"})
    void acceptsPasswordsWithLettersAndDigitsOfAtLeast8Chars(String password) {
        assertThat(PasswordPolicy.isValid(password)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"abcdef1", "abcdefgh", "12345678", "        ", "!!!!!!!!"})
    void rejectsTooShortOrMissingLetterOrDigit(String password) {
        assertThat(PasswordPolicy.isValid(password)).isFalse();
    }

    @Test
    void rejectsNull() {
        assertThat(PasswordPolicy.isValid(null)).isFalse();
    }

    @Test
    void acceptsExactly72BytesAndRejects73_becauseBcryptIgnoresTheRest() {
        String ok = "a1" + "x".repeat(70);
        String tooLong = "a1" + "x".repeat(71);
        assertThat(ok.getBytes(java.nio.charset.StandardCharsets.UTF_8)).hasSize(72);
        assertThat(PasswordPolicy.isValid(ok)).isTrue();
        assertThat(PasswordPolicy.isValid(tooLong)).isFalse();
    }

    @Test
    void countsBytesNotCharacters_soMultiByteVietnameseCanExceedTheLimit() {
        String password = "a1" + "ệ".repeat(24); // 2 + 24*3 = 74 byte nhưng chỉ 26 ký tự
        assertThat(PasswordPolicy.isValid(password)).isFalse();
    }
}
