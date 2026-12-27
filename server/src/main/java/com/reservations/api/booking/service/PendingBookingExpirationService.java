package com.reservations.api.booking.service;

import com.reservations.api.booking.domain.Booking;
import com.reservations.api.booking.domain.BookingEventType;
import com.reservations.api.booking.domain.BookingStatus;
import com.reservations.api.booking.repository.BookingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class PendingBookingExpirationService {

    private final BookingRepository bookingRepository;
    private final BookingHistoryRecorder bookingHistoryRecorder;

    public PendingBookingExpirationService(
            BookingRepository bookingRepository,
            BookingHistoryRecorder bookingHistoryRecorder) {
        this.bookingRepository = bookingRepository;
        this.bookingHistoryRecorder = bookingHistoryRecorder;
    }

    /**
     * Lazily expires the due PENDING bookings of a resource in an independent transaction so the
     * expiration is preserved even if the caller later fails or rolls back.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void expireForResource(UUID resourceId, Instant now) {
        Objects.requireNonNull(resourceId, "resourceId must not be null");
        Objects.requireNonNull(now, "now must not be null");
        expire(bookingRepository.findExpiredPendingByResourceForUpdate(resourceId, now), now);
    }

    /**
     * Lazily expires the due PENDING booking of a normalized email in an independent transaction
     * so the expiration and key release are preserved even if the caller later fails or rolls back.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void expireForEmail(String emailNormalized, Instant now) {
        Objects.requireNonNull(emailNormalized, "emailNormalized must not be null");
        Objects.requireNonNull(now, "now must not be null");
        expire(bookingRepository.findExpiredPendingByEmailForUpdate(emailNormalized, now), now);
    }

    private void expire(List<Booking> dueBookings, Instant now) {
        for (Booking booking : dueBookings) {
            booking.expire(now);
            bookingHistoryRecorder.record(
                    booking,
                    BookingEventType.EXPIRED,
                    BookingStatus.PENDING,
                    now,
                    null,
                    null);
        }
    }
}
