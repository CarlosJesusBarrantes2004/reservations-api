package com.reservations.api.booking.domain;

import com.reservations.api.resource.domain.Resource;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.Check;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(
        name = "bookings",
        indexes = @Index(
                name = "ix_bookings_resource_status_start",
                columnList = "resource_id, status, start_at"))
@Check(name = "ck_bookings_end_after_start", constraints = "end_at > start_at")
@Check(name = "ck_bookings_status", constraints = "status IN ('PENDING', 'CONFIRMED', 'CANCELLED', 'EXPIRED')")
public class Booking {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "resource_id", nullable = false)
    private Resource resource;

    @Column(name = "start_at", nullable = false)
    private Instant startAt;

    @Column(name = "end_at", nullable = false)
    private Instant endAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private BookingStatus status;

    protected Booking() {
    }

    public Booking(Resource resource, Instant startAt, Instant endAt, BookingStatus status) {
        this.id = UUID.randomUUID();
        this.resource = Objects.requireNonNull(resource, "resource must not be null");
        this.startAt = Objects.requireNonNull(startAt, "startAt must not be null");
        this.endAt = Objects.requireNonNull(endAt, "endAt must not be null");
        this.status = Objects.requireNonNull(status, "status must not be null");
    }

    public UUID getId() {
        return id;
    }

    public Resource getResource() {
        return resource;
    }

    public Instant getStartAt() {
        return startAt;
    }

    public Instant getEndAt() {
        return endAt;
    }

    public BookingStatus getStatus() {
        return status;
    }
}
