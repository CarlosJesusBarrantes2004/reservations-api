package com.reservations.api.booking.domain;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BookingKeysTest {

    private static final UUID RESOURCE_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID OTHER_RESOURCE_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final Instant START_AT = Instant.parse("2026-12-21T09:00:00Z");

    @Test
    void occupancyKeyUsesResourceIdAndUtcStart() {
        assertThat(BookingKeys.occupancyKey(RESOURCE_ID, START_AT))
                .isEqualTo("11111111-1111-1111-1111-111111111111|2026-12-21T09:00:00Z");
    }

    @Test
    void occupancyKeyIsStableForSameInstantExpressedWithDifferentOffset() {
        Instant sameInstantWithOffset = Instant.parse("2026-12-21T04:00:00-05:00");

        assertThat(BookingKeys.occupancyKey(RESOURCE_ID, sameInstantWithOffset))
                .isEqualTo(BookingKeys.occupancyKey(RESOURCE_ID, START_AT));
    }

    @Test
    void occupancyKeyDiffersByResource() {
        assertThat(BookingKeys.occupancyKey(RESOURCE_ID, START_AT))
                .isNotEqualTo(BookingKeys.occupancyKey(OTHER_RESOURCE_ID, START_AT));
    }

    @Test
    void occupancyKeyDiffersByStart() {
        assertThat(BookingKeys.occupancyKey(RESOURCE_ID, START_AT))
                .isNotEqualTo(BookingKeys.occupancyKey(RESOURCE_ID, START_AT.plusSeconds(1800)));
    }

    @Test
    void terminalKeyIsUniquePerBookingId() {
        UUID id = UUID.fromString("33333333-3333-3333-3333-333333333333");
        UUID otherId = UUID.fromString("44444444-4444-4444-4444-444444444444");

        assertThat(BookingKeys.terminalKey(id))
                .isEqualTo("#33333333-3333-3333-3333-333333333333")
                .isNotEqualTo(BookingKeys.terminalKey(otherId));
    }

    @Test
    void rejectsNullArguments() {
        assertThatThrownBy(() -> BookingKeys.occupancyKey(null, START_AT))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> BookingKeys.occupancyKey(RESOURCE_ID, null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> BookingKeys.terminalKey(null))
                .isInstanceOf(NullPointerException.class);
    }
}
