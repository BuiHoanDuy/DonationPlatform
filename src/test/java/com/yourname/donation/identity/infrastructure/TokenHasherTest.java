package com.yourname.donation.identity.infrastructure;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TokenHasherTest {

    @Test
    void sha256Hex_matchesKnownVector() {
        assertThat(TokenHasher.sha256Hex("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void generateToken_isLongRandomAndUrlSafe() {
        String a = TokenHasher.generateToken();
        String b = TokenHasher.generateToken();
        assertThat(a).isNotEqualTo(b);
        assertThat(a).hasSizeGreaterThanOrEqualTo(43);          // 32 byte base64url, không padding
        assertThat(a).matches("^[A-Za-z0-9_-]+$");
    }
}
