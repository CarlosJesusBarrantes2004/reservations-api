package com.reservations.api.booking.service;

import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BookingEmailNormalizerTest {

    private final BookingEmailNormalizer normalizer = new BookingEmailNormalizer();

    @Test
    void stripsOuterWhitespaceAndLowercasesEmail() {
        assertThat(normalizer.normalize("  Alice.Smith+Test@Example.COM  "))
                .isEqualTo("alice.smith+test@example.com");
    }

    @Test
    void keepsInternalWhitespaceUntouched() {
        assertThat(normalizer.normalize("  Alice  Smith@Example.com  "))
                .isEqualTo("alice  smith@example.com");
    }

    @Test
    void lowercasesIndependentlyOfDefaultLocale() {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));

            assertThat(normalizer.normalize("INFO@EXAMPLE.COM"))
                    .isEqualTo("info@example.com");
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    void rejectsNullEmail() {
        assertThatThrownBy(() -> normalizer.normalize(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsEmptyOrBlankEmail() {
        assertThatThrownBy(() -> normalizer.normalize(""))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> normalizer.normalize("   "))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
