package com.reservations.api.shared.error;

import java.time.Instant;

public record SuggestedSlot(Instant startAt, Instant endAt) {
}
