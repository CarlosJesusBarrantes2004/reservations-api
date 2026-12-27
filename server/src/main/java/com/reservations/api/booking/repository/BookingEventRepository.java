package com.reservations.api.booking.repository;

import com.reservations.api.booking.domain.BookingEvent;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface BookingEventRepository extends Repository<BookingEvent, Long> {

    BookingEvent save(BookingEvent event);

    @Query("""
            select e from BookingEvent e
            where e.booking.id = :bookingId
            order by e.occurredAt asc, e.id asc
            """)
    List<BookingEvent> findByBookingIdOrderByOccurredAtAscIdAsc(
            @Param("bookingId") UUID bookingId);
}
