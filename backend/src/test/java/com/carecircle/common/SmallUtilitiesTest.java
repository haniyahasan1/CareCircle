package com.carecircle.common;

import com.carecircle.common.security.SecureTokens;
import com.carecircle.common.validation.TimeZoneValidator;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class SmallUtilitiesTest {

    @Test
    void tokensAreUniqueAndUrlSafe() {
        Set<String> tokens = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            tokens.add(SecureTokens.generate());
        }
        assertThat(tokens).hasSize(1000);
        assertThat(tokens).allMatch(t -> t.matches("[A-Za-z0-9_-]{43}"));
    }

    @Test
    void tokenHashIsStableSha256Hex() {
        assertThat(SecureTokens.hash("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
                .isEqualTo(SecureTokens.hash("abc"));
    }

    @Test
    void timeZoneValidatorAcceptsIanaZonesOnly() {
        TimeZoneValidator validator = new TimeZoneValidator();

        assertThat(validator.isValid("America/Toronto", null)).isTrue();
        assertThat(validator.isValid("Europe/London", null)).isTrue();
        assertThat(validator.isValid(null, null)).isTrue(); // left to @NotBlank
        assertThat(validator.isValid("Mars/Olympus", null)).isFalse();
        assertThat(validator.isValid("EST5", null)).isFalse();
    }
}
