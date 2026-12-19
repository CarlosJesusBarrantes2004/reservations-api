package com.reservations.api.resource.domain;

import java.time.Instant;

public record Slot(Instant startAt, Instant endAt) {
}
