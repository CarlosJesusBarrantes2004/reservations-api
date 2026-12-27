package com.reservations.api.booking.service;

import com.reservations.api.booking.api.dto.BookingEventResponse;
import com.reservations.api.booking.api.dto.BookingMapper;
import com.reservations.api.booking.api.dto.BookingResponse;
import com.reservations.api.booking.domain.Booking;
import com.reservations.api.booking.domain.BookingEvent;
import com.reservations.api.booking.domain.BookingEventType;
import com.reservations.api.booking.domain.BookingNotFoundException;
import com.reservations.api.booking.domain.BookingStatus;
import com.reservations.api.booking.notification.BookingNotificationPort;
import com.reservations.api.booking.repository.BookingEventRepository;
import com.reservations.api.booking.repository.BookingRepository;
import com.reservations.api.resource.domain.Resource;
import com.reservations.api.resource.domain.ResourceType;
import com.reservations.api.resource.domain.ScheduleWindow;
import com.reservations.api.shared.error.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookingHistoryServiceTest {

    private static final Instant RESOURCE_CREATED_AT = Instant.parse("2026-12-01T00:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-19T12:00:00Z");
    private static final Instant START_AT = Instant.parse("2026-12-21T13:00:00Z");
    private static final Instant END_AT = Instant.parse("2026-12-21T14:00:00Z");
    private static final Instant PREVIOUS_START_AT = Instant.parse("2026-12-21T11:00:00Z");
    private static final Instant PREVIOUS_END_AT = Instant.parse("2026-12-21T12:00:00Z");
    private static final Duration SLOT_DURATION = Duration.ofMinutes(60);
    private static final Duration PENDING_EXPIRATION = Duration.ofMinutes(5);

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private BookingEventRepository bookingEventRepository;

    @Mock
    private PendingBookingExpirationService pendingBookingExpirationService;

    @Mock
    private BookingNotificationPort notificationPort;

    private BookingHistoryService service;

    @BeforeEach
    void setUp() {
        service = new BookingHistoryService(bookingRepository, bookingEventRepository);
    }

    @Test
    void getBookingReturnsMappedResponseForExistingBooking() {
        Booking booking = booking(BookingStatus.CONFIRMED);
        UUID bookingId = booking.getId();
        when(bookingRepository.findById(bookingId)).thenReturn(Optional.of(booking));

        BookingResponse response = service.getBooking(bookingId);

        assertThat(response).isEqualTo(BookingMapper.toResponse(booking));
        assertThat(response.id()).isEqualTo(bookingId);
        assertThat(response.status()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(response.clientName()).isEqualTo("Ana Pérez");
        assertThat(response.email()).isEqualTo("ana@example.com");
        assertThat(response.phone()).isEqualTo("+5491112345678");
        assertThat(response.note()).isEqualTo("Primera visita");
        verify(bookingRepository).findById(bookingId);
        verifyNoInteractions(bookingEventRepository, pendingBookingExpirationService, notificationPort);
    }

    @Test
    void getBookingReturnsCancelledBookingOnInactiveResource() {
        Resource resource = resource(true);
        resource.deactivate(NOW.minus(Duration.ofHours(1)));
        Booking booking = booking(resource, BookingStatus.CANCELLED);
        UUID bookingId = booking.getId();
        when(bookingRepository.findById(bookingId)).thenReturn(Optional.of(booking));

        BookingResponse response = service.getBooking(bookingId);

        assertThat(response.id()).isEqualTo(bookingId);
        assertThat(response.status()).isEqualTo(BookingStatus.CANCELLED);
        verify(bookingRepository).findById(bookingId);
        verifyNoInteractions(bookingEventRepository, pendingBookingExpirationService, notificationPort);
    }

    @Test
    void getBookingThrowsNotFoundWhenBookingDoesNotExist() {
        UUID bookingId = UUID.randomUUID();
        when(bookingRepository.findById(bookingId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getBooking(bookingId))
                .isInstanceOfSatisfying(BookingNotFoundException.class, exception -> {
                    assertThat(exception.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.BOOKING_NOT_FOUND);
                    assertThat(exception.getMessage())
                            .isEqualTo("No se encontró la reserva con id '" + bookingId + "'.");
                });

        verify(bookingRepository).findById(bookingId);
        verifyNoInteractions(bookingEventRepository, pendingBookingExpirationService, notificationPort);
    }

    @Test
    void getHistoryVerifiesExistenceThenReturnsMappedEventsInRepositoryOrder() {
        Booking booking = booking(BookingStatus.CONFIRMED);
        UUID bookingId = booking.getId();
        BookingEvent first = event(
                booking,
                BookingEventType.CREATED,
                Instant.parse("2026-12-19T12:00:00Z"),
                null,
                BookingStatus.PENDING,
                START_AT,
                END_AT,
                null,
                null);
        BookingEvent second = event(
                booking,
                BookingEventType.CONFIRMED,
                Instant.parse("2026-12-19T12:00:00Z"),
                BookingStatus.PENDING,
                BookingStatus.CONFIRMED,
                START_AT,
                END_AT,
                null,
                null);
        BookingEvent third = event(
                booking,
                BookingEventType.RESCHEDULED,
                Instant.parse("2026-12-19T12:02:00Z"),
                BookingStatus.CONFIRMED,
                BookingStatus.CONFIRMED,
                START_AT,
                END_AT,
                PREVIOUS_START_AT,
                PREVIOUS_END_AT);
        when(bookingRepository.existsById(bookingId)).thenReturn(true);
        when(bookingEventRepository.findByBookingIdOrderByOccurredAtAscIdAsc(bookingId))
                .thenReturn(List.of(first, second, third));

        List<BookingEventResponse> history = service.getHistory(bookingId);

        assertThat(history).containsExactly(
                new BookingEventResponse(
                        BookingEventType.CREATED,
                        Instant.parse("2026-12-19T12:00:00Z"),
                        null,
                        BookingStatus.PENDING,
                        START_AT,
                        END_AT,
                        null,
                        null),
                new BookingEventResponse(
                        BookingEventType.CONFIRMED,
                        Instant.parse("2026-12-19T12:00:00Z"),
                        BookingStatus.PENDING,
                        BookingStatus.CONFIRMED,
                        START_AT,
                        END_AT,
                        null,
                        null),
                new BookingEventResponse(
                        BookingEventType.RESCHEDULED,
                        Instant.parse("2026-12-19T12:02:00Z"),
                        BookingStatus.CONFIRMED,
                        BookingStatus.CONFIRMED,
                        START_AT,
                        END_AT,
                        PREVIOUS_START_AT,
                        PREVIOUS_END_AT));
        assertThat(history.toString())
                .doesNotContain("Ana Pérez")
                .doesNotContain("ana@example.com")
                .doesNotContain("+5491112345678")
                .doesNotContain("Primera visita");

        InOrder order = inOrder(bookingRepository, bookingEventRepository);
        order.verify(bookingRepository).existsById(bookingId);
        order.verify(bookingEventRepository).findByBookingIdOrderByOccurredAtAscIdAsc(bookingId);
        verifyNoInteractions(pendingBookingExpirationService, notificationPort);
    }

    @Test
    void getHistoryReturnsEmptyListWhenBookingExistsWithoutEvents() {
        UUID bookingId = UUID.randomUUID();
        when(bookingRepository.existsById(bookingId)).thenReturn(true);
        when(bookingEventRepository.findByBookingIdOrderByOccurredAtAscIdAsc(bookingId))
                .thenReturn(List.of());

        List<BookingEventResponse> history = service.getHistory(bookingId);

        assertThat(history).isEmpty();
        verify(bookingRepository).existsById(bookingId);
        verify(bookingEventRepository).findByBookingIdOrderByOccurredAtAscIdAsc(bookingId);
        verifyNoInteractions(pendingBookingExpirationService, notificationPort);
    }

    @Test
    void getHistoryThrowsNotFoundWithoutQueryingEventsWhenBookingDoesNotExist() {
        UUID bookingId = UUID.randomUUID();
        when(bookingRepository.existsById(bookingId)).thenReturn(false);

        assertThatThrownBy(() -> service.getHistory(bookingId))
                .isInstanceOfSatisfying(BookingNotFoundException.class, exception -> {
                    assertThat(exception.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.BOOKING_NOT_FOUND);
                });

        verify(bookingRepository).existsById(bookingId);
        verifyNoInteractions(bookingEventRepository, pendingBookingExpirationService, notificationPort);
    }

    private static BookingEvent event(
            Booking booking,
            BookingEventType eventType,
            Instant occurredAt,
            BookingStatus fromStatus,
            BookingStatus toStatus,
            Instant startAt,
            Instant endAt,
            Instant previousStartAt,
            Instant previousEndAt) {
        return new BookingEvent(
                booking,
                booking.getResource().getId(),
                eventType,
                occurredAt,
                fromStatus,
                toStatus,
                startAt,
                endAt,
                previousStartAt,
                previousEndAt);
    }

    private static Booking booking(BookingStatus status) {
        return booking(resource(true), status);
    }

    private static Booking booking(Resource resource, BookingStatus status) {
        Booking booking = new Booking(
                resource,
                START_AT,
                END_AT,
                "Ana Pérez",
                "ana@example.com",
                "ana@example.com",
                "+5491112345678",
                "Primera visita",
                PENDING_EXPIRATION,
                NOW);
        switch (status) {
            case PENDING -> {
            }
            case CONFIRMED -> booking.confirm(NOW.plusSeconds(30));
            case CANCELLED -> booking.cancel(NOW.plusSeconds(30));
            case EXPIRED -> booking.expire(NOW.plusSeconds(30));
        }
        return booking;
    }

    private static Resource resource(boolean active) {
        Resource resource = new Resource(
                "Cancha 1",
                "cancha 1",
                ResourceType.COURT,
                10,
                "Sede Norte",
                "Cancha de fútbol 5",
                "America/Argentina/Buenos_Aires",
                60,
                0,
                List.of(new ScheduleWindow(
                        DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(12, 0))),
                RESOURCE_CREATED_AT);
        if (!active) {
            resource.deactivate(NOW.minus(Duration.ofHours(1)));
        }
        return resource;
    }
}
