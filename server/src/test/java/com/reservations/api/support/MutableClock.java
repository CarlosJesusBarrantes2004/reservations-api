package com.reservations.api.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Controllable clock for integration and concurrency tests. Time only advances when the test
 * explicitly sets or advances it, keeping temporal behavior deterministic without sleeps.
 */
public final class MutableClock extends Clock {

    private final AtomicReference<Instant> current;
    private final ZoneId zone;

    public MutableClock(Instant initialInstant) {
        this(initialInstant, ZoneOffset.UTC);
    }

    public MutableClock(Instant initialInstant, ZoneId zone) {
        this(
                new AtomicReference<>(Objects.requireNonNull(initialInstant, "initialInstant must not be null")),
                Objects.requireNonNull(zone, "zone must not be null"));
    }

    private MutableClock(AtomicReference<Instant> current, ZoneId zone) {
        this.current = current;
        this.zone = zone;
    }

    public void setInstant(Instant instant) {
        current.set(Objects.requireNonNull(instant, "instant must not be null"));
    }

    public void advance(Duration duration) {
        Objects.requireNonNull(duration, "duration must not be null");
        current.updateAndGet(instant -> instant.plus(duration));
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return new MutableClock(current, Objects.requireNonNull(zone, "zone must not be null"));
    }

    @Override
    public Instant instant() {
        return current.get();
    }
}
