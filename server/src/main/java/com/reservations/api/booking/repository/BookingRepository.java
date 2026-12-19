package com.reservations.api.booking.repository;

import com.reservations.api.booking.domain.Booking;
import com.reservations.api.booking.domain.BookingStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.UUID;

public interface BookingRepository extends JpaRepository<Booking, UUID> {

    /**
     * Locking contract: every booking creation must first acquire the resource row lock via
     * {@code ResourceRepository.findByIdForUpdate(id)} in the same transaction, before inserting
     * the booking. This makes this existence check and the resource deactivation atomic with
     * respect to concurrent booking creation.
     *
     * @return true if the resource has a booking whose start is at or after {@code now} and whose
     * status is included in {@code statuses}.
     */
    @Query("""
            select case when count(b) > 0 then true else false end
            from Booking b
            where b.resource.id = :resourceId
              and b.status in :statuses
              and b.startAt >= :now
            """)
    boolean existsBlockingFuture(
            @Param("resourceId") UUID resourceId,
            @Param("statuses") Collection<BookingStatus> statuses,
            @Param("now") Instant now);
}
