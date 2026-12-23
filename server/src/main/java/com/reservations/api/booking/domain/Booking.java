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
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import org.hibernate.annotations.Check;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(
        name = "bookings",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "ux_bookings_occupancy_key",
                        columnNames = "occupancy_key"),
                @UniqueConstraint(
                        name = "ux_bookings_pending_email_key",
                        columnNames = "pending_email_key")
        },
        indexes = {
                @Index(
                        name = "ix_bookings_resource_status_start",
                        columnList = "resource_id, status, start_at"),
                @Index(
                        name = "ix_bookings_resource_start",
                        columnList = "resource_id, start_at"),
                @Index(
                        name = "ix_bookings_resource_status_expires",
                        columnList = "resource_id, status, expires_at"),
                @Index(
                        name = "ix_bookings_email_status",
                        columnList = "email_normalized, status")
        })
@Check(name = "ck_bookings_end_after_start", constraints = "end_at > start_at")
@Check(name = "ck_bookings_status", constraints = "status IN ('PENDING', 'CONFIRMED', 'CANCELLED', 'EXPIRED')")
@Check(name = "ck_bookings_pending_requires_expiry", constraints = "status <> 'PENDING' OR expires_at IS NOT NULL")
@Check(name = "ck_bookings_expiry_not_after_start", constraints = "expires_at IS NULL OR expires_at <= start_at")
@Check(name = "ck_bookings_terminal_keys", constraints = "status IN ('PENDING', 'CONFIRMED') OR occupancy_key LIKE '#%'")
@Check(name = "ck_bookings_pending_key", constraints = "status = 'PENDING' OR pending_email_key LIKE '#%'")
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

    @Column(name = "client_name", nullable = false, length = 100)
    private String clientName;

    @Column(name = "email", nullable = false, length = 150)
    private String email;

    @Column(name = "email_normalized", nullable = false, length = 150)
    private String emailNormalized;

    @Column(name = "phone", length = 30)
    private String phone;

    @Column(name = "note", length = 500)
    private String note;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "expired_at")
    private Instant expiredAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "reprogrammed_at")
    private Instant reprogrammedAt;

    @Column(name = "previous_start_at")
    private Instant previousStartAt;

    @Column(name = "previous_end_at")
    private Instant previousEndAt;

    @Column(name = "occupancy_key", nullable = false, length = 100)
    private String occupancyKey;

    @Column(name = "pending_email_key", nullable = false, length = 150)
    private String pendingEmailKey;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected Booking() {
    }

    public Booking(
            Resource resource,
            Instant startAt,
            Instant endAt,
            String clientName,
            String email,
            String emailNormalized,
            String phone,
            String note,
            Duration pendingExpiration,
            Instant now) {
        Objects.requireNonNull(pendingExpiration, "pendingExpiration must not be null");
        if (pendingExpiration.isZero() || pendingExpiration.isNegative()) {
            throw new IllegalArgumentException("pendingExpiration must be positive");
        }
        requireValidSlot(startAt, endAt);
        this.id = UUID.randomUUID();
        this.resource = Objects.requireNonNull(resource, "resource must not be null");
        this.startAt = startAt;
        this.endAt = endAt;
        this.status = BookingStatus.PENDING;
        this.clientName = Objects.requireNonNull(clientName, "clientName must not be null");
        this.email = Objects.requireNonNull(email, "email must not be null");
        this.emailNormalized = Objects.requireNonNull(emailNormalized, "emailNormalized must not be null");
        this.phone = phone;
        this.note = note;
        Instant nowValue = Objects.requireNonNull(now, "now must not be null");
        Instant candidateExpiration = nowValue.plus(pendingExpiration);
        this.expiresAt = candidateExpiration.isAfter(startAt) ? startAt : candidateExpiration;
        this.createdAt = nowValue;
        this.updatedAt = nowValue;
        this.occupancyKey = BookingKeys.occupancyKey(resource.getId(), startAt);
        this.pendingEmailKey = emailNormalized;
    }

    public void confirm(Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        if (status != BookingStatus.PENDING) {
            throw new IllegalStateException("Only PENDING bookings can be confirmed");
        }
        this.status = BookingStatus.CONFIRMED;
        this.confirmedAt = now;
        this.updatedAt = now;
        this.pendingEmailKey = BookingKeys.terminalKey(id);
    }

    public void cancel(Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        if (status != BookingStatus.PENDING && status != BookingStatus.CONFIRMED) {
            throw new IllegalStateException("Only PENDING or CONFIRMED bookings can be cancelled");
        }
        this.status = BookingStatus.CANCELLED;
        this.cancelledAt = now;
        this.updatedAt = now;
        String terminalKey = BookingKeys.terminalKey(id);
        this.occupancyKey = terminalKey;
        this.pendingEmailKey = terminalKey;
    }

    public void expire(Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        if (status != BookingStatus.PENDING) {
            throw new IllegalStateException("Only PENDING bookings can expire");
        }
        this.status = BookingStatus.EXPIRED;
        this.expiredAt = now;
        this.updatedAt = now;
        String terminalKey = BookingKeys.terminalKey(id);
        this.occupancyKey = terminalKey;
        this.pendingEmailKey = terminalKey;
    }

    public void reschedule(Instant newStartAt, Instant newEndAt, Instant now) {
        requireValidSlot(newStartAt, newEndAt);
        Objects.requireNonNull(now, "now must not be null");
        if (status != BookingStatus.CONFIRMED) {
            throw new IllegalStateException("Only CONFIRMED bookings can be rescheduled");
        }
        this.previousStartAt = this.startAt;
        this.previousEndAt = this.endAt;
        this.startAt = newStartAt;
        this.endAt = newEndAt;
        this.occupancyKey = BookingKeys.occupancyKey(resource.getId(), newStartAt);
        this.reprogrammedAt = now;
        this.updatedAt = now;
    }

    private static void requireValidSlot(Instant startAt, Instant endAt) {
        Objects.requireNonNull(startAt, "startAt must not be null");
        Objects.requireNonNull(endAt, "endAt must not be null");
        if (!endAt.isAfter(startAt)) {
            throw new IllegalArgumentException("endAt must be after startAt");
        }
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

    public String getClientName() {
        return clientName;
    }

    public String getEmail() {
        return email;
    }

    public String getEmailNormalized() {
        return emailNormalized;
    }

    public String getPhone() {
        return phone;
    }

    public String getNote() {
        return note;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getExpiredAt() {
        return expiredAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getConfirmedAt() {
        return confirmedAt;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public Instant getReprogrammedAt() {
        return reprogrammedAt;
    }

    public Instant getPreviousStartAt() {
        return previousStartAt;
    }

    public Instant getPreviousEndAt() {
        return previousEndAt;
    }

    public String getOccupancyKey() {
        return occupancyKey;
    }

    public String getPendingEmailKey() {
        return pendingEmailKey;
    }

    public long getVersion() {
        return version;
    }
}
