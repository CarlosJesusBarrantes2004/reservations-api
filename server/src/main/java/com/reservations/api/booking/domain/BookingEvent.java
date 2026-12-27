package com.reservations.api.booking.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.Check;
import org.hibernate.annotations.Immutable;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Immutable
@Table(
        name = "booking_events",
        indexes = {
                @Index(
                        name = "ix_booking_events_booking_occurred",
                        columnList = "booking_id, occurred_at, id")
        })
@Check(
        name = "ck_booking_events_event_type",
        constraints = "event_type IN ('CREATED', 'CONFIRMED', 'CANCELLED', 'RESCHEDULED', 'EXPIRED')")
@Check(
        name = "ck_booking_events_from_status",
        constraints = "from_status IS NULL OR from_status IN ('PENDING', 'CONFIRMED', 'CANCELLED', 'EXPIRED')")
@Check(
        name = "ck_booking_events_to_status",
        constraints = "to_status IN ('PENDING', 'CONFIRMED', 'CANCELLED', 'EXPIRED')")
@Check(
        name = "ck_booking_events_transition",
        constraints = "(event_type = 'CREATED' AND from_status IS NULL AND to_status = 'PENDING')"
                + " OR (event_type = 'CONFIRMED' AND from_status IS NOT NULL AND from_status = 'PENDING'"
                + " AND to_status = 'CONFIRMED')"
                + " OR (event_type = 'CANCELLED' AND from_status IS NOT NULL"
                + " AND from_status IN ('PENDING', 'CONFIRMED') AND to_status = 'CANCELLED')"
                + " OR (event_type = 'RESCHEDULED' AND from_status IS NOT NULL"
                + " AND from_status = 'CONFIRMED' AND to_status = 'CONFIRMED')"
                + " OR (event_type = 'EXPIRED' AND from_status IS NOT NULL AND from_status = 'PENDING'"
                + " AND to_status = 'EXPIRED')")
@Check(
        name = "ck_booking_events_reschedule_slots",
        constraints = "(event_type = 'RESCHEDULED' AND previous_start_at IS NOT NULL"
                + " AND previous_end_at IS NOT NULL AND previous_end_at > previous_start_at)"
                + " OR (event_type <> 'RESCHEDULED' AND previous_start_at IS NULL"
                + " AND previous_end_at IS NULL)")
@Check(
        name = "ck_booking_events_slot_order",
        constraints = "end_at > start_at")
public class BookingEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "booking_id",
            nullable = false,
            updatable = false,
            foreignKey = @ForeignKey(name = "fk_booking_events_booking"))
    private Booking booking;

    @Column(name = "resource_id", nullable = false, updatable = false)
    private UUID resourceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, updatable = false, length = 20)
    private BookingEventType eventType;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", updatable = false, length = 20)
    private BookingStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false, updatable = false, length = 20)
    private BookingStatus toStatus;

    @Column(name = "start_at", nullable = false, updatable = false)
    private Instant startAt;

    @Column(name = "end_at", nullable = false, updatable = false)
    private Instant endAt;

    @Column(name = "previous_start_at", updatable = false)
    private Instant previousStartAt;

    @Column(name = "previous_end_at", updatable = false)
    private Instant previousEndAt;

    protected BookingEvent() {
    }

    public BookingEvent(
            Booking booking,
            UUID resourceId,
            BookingEventType eventType,
            Instant occurredAt,
            BookingStatus fromStatus,
            BookingStatus toStatus,
            Instant startAt,
            Instant endAt,
            Instant previousStartAt,
            Instant previousEndAt) {
        this.booking = Objects.requireNonNull(booking, "booking must not be null");
        this.resourceId = Objects.requireNonNull(resourceId, "resourceId must not be null");
        this.eventType = Objects.requireNonNull(eventType, "eventType must not be null");
        this.occurredAt = Objects.requireNonNull(occurredAt, "occurredAt must not be null");
        this.fromStatus = fromStatus;
        this.toStatus = Objects.requireNonNull(toStatus, "toStatus must not be null");
        this.startAt = Objects.requireNonNull(startAt, "startAt must not be null");
        this.endAt = Objects.requireNonNull(endAt, "endAt must not be null");
        if (!endAt.isAfter(startAt)) {
            throw new IllegalArgumentException("endAt must be after startAt");
        }
        this.previousStartAt = previousStartAt;
        this.previousEndAt = previousEndAt;
    }

    public Long getId() {
        return id;
    }

    public Booking getBooking() {
        return booking;
    }

    public UUID getResourceId() {
        return resourceId;
    }

    public BookingEventType getEventType() {
        return eventType;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public BookingStatus getFromStatus() {
        return fromStatus;
    }

    public BookingStatus getToStatus() {
        return toStatus;
    }

    public Instant getStartAt() {
        return startAt;
    }

    public Instant getEndAt() {
        return endAt;
    }

    public Instant getPreviousStartAt() {
        return previousStartAt;
    }

    public Instant getPreviousEndAt() {
        return previousEndAt;
    }
}
