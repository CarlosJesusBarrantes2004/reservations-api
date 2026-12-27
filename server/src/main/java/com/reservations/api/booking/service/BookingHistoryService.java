package com.reservations.api.booking.service;

import com.reservations.api.booking.api.dto.BookingEventMapper;
import com.reservations.api.booking.api.dto.BookingEventResponse;
import com.reservations.api.booking.api.dto.BookingMapper;
import com.reservations.api.booking.api.dto.BookingResponse;
import com.reservations.api.booking.domain.Booking;
import com.reservations.api.booking.domain.BookingNotFoundException;
import com.reservations.api.booking.repository.BookingEventRepository;
import com.reservations.api.booking.repository.BookingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class BookingHistoryService {

    private final BookingRepository bookingRepository;
    private final BookingEventRepository bookingEventRepository;

    public BookingHistoryService(
            BookingRepository bookingRepository,
            BookingEventRepository bookingEventRepository) {
        this.bookingRepository = bookingRepository;
        this.bookingEventRepository = bookingEventRepository;
    }

    @Transactional(readOnly = true)
    public BookingResponse getBooking(UUID bookingId) {
        Objects.requireNonNull(bookingId, "bookingId must not be null");
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new BookingNotFoundException(bookingId));
        return BookingMapper.toResponse(booking);
    }

    @Transactional(readOnly = true)
    public List<BookingEventResponse> getHistory(UUID bookingId) {
        Objects.requireNonNull(bookingId, "bookingId must not be null");
        if (!bookingRepository.existsById(bookingId)) {
            throw new BookingNotFoundException(bookingId);
        }
        return bookingEventRepository.findByBookingIdOrderByOccurredAtAscIdAsc(bookingId)
                .stream()
                .map(BookingEventMapper::toResponse)
                .toList();
    }
}
