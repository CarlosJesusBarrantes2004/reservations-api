package com.reservations.api.booking.api;

import com.reservations.api.booking.api.dto.AvailabilityResponse;
import com.reservations.api.booking.api.dto.BookingEventResponse;
import com.reservations.api.booking.api.dto.BookingResponse;
import com.reservations.api.booking.api.dto.CancelBookingRequest;
import com.reservations.api.booking.api.dto.ConfirmBookingRequest;
import com.reservations.api.booking.api.dto.CreateBookingRequest;
import com.reservations.api.booking.api.dto.RescheduleBookingRequest;
import com.reservations.api.booking.service.BookingHistoryService;
import com.reservations.api.booking.service.BookingService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class BookingController {

    private final BookingService bookingService;
    private final BookingHistoryService bookingHistoryService;

    public BookingController(
            BookingService bookingService,
            BookingHistoryService bookingHistoryService) {
        this.bookingService = bookingService;
        this.bookingHistoryService = bookingHistoryService;
    }

    @GetMapping("/resources/{resourceId}/availability")
    public AvailabilityResponse availability(
            @PathVariable("resourceId") UUID resourceId,
            @RequestParam(name = "from") LocalDate from,
            @RequestParam(name = "to") LocalDate to) {
        return bookingService.availability(resourceId, from, to);
    }

    @PostMapping("/bookings")
    public ResponseEntity<BookingResponse> create(@Valid @RequestBody CreateBookingRequest request) {
        BookingResponse created = bookingService.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping("/bookings/{bookingId}")
    public BookingResponse getBooking(@PathVariable("bookingId") UUID bookingId) {
        return bookingHistoryService.getBooking(bookingId);
    }

    @GetMapping("/bookings/{bookingId}/history")
    public List<BookingEventResponse> getBookingHistory(
            @PathVariable("bookingId") UUID bookingId) {
        return bookingHistoryService.getHistory(bookingId);
    }

    @PostMapping("/bookings/{bookingId}/confirm")
    public BookingResponse confirm(
            @PathVariable("bookingId") UUID bookingId,
            @Valid @RequestBody ConfirmBookingRequest request) {
        return bookingService.confirm(bookingId, request.email());
    }

    @PostMapping("/bookings/{bookingId}/cancel")
    public BookingResponse cancel(
            @PathVariable("bookingId") UUID bookingId,
            @Valid @RequestBody CancelBookingRequest request) {
        return bookingService.cancel(bookingId, request.email());
    }

    @PostMapping("/bookings/{bookingId}/reschedule")
    public BookingResponse reschedule(
            @PathVariable("bookingId") UUID bookingId,
            @Valid @RequestBody RescheduleBookingRequest request) {
        return bookingService.reschedule(bookingId, request.startAt(), request.email());
    }

    @GetMapping("/resources/{resourceId}/bookings")
    public List<BookingResponse> listByResource(
            @PathVariable("resourceId") UUID resourceId,
            @RequestParam(name = "from") LocalDate from,
            @RequestParam(name = "to") LocalDate to) {
        return bookingService.listByResource(resourceId, from, to);
    }
}
