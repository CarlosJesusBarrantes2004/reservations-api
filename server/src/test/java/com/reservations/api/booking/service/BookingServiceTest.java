package com.reservations.api.booking.service;

import com.reservations.api.booking.api.dto.AvailabilityResponse;
import com.reservations.api.booking.api.dto.BookingMapper;
import com.reservations.api.booking.api.dto.BookingResponse;
import com.reservations.api.booking.api.dto.SlotAvailabilityResponse;
import com.reservations.api.booking.domain.Booking;
import com.reservations.api.booking.domain.BookingStatus;
import com.reservations.api.booking.domain.InvalidDateRangeException;
import com.reservations.api.booking.domain.ResourceInactiveException;
import com.reservations.api.booking.repository.BookingRepository;
import com.reservations.api.resource.domain.Resource;
import com.reservations.api.resource.domain.ResourceNotFoundException;
import com.reservations.api.resource.domain.ResourceType;
import com.reservations.api.resource.domain.ScheduleWindow;
import com.reservations.api.resource.repository.ResourceRepository;
import com.reservations.api.shared.error.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-19T12:00:00Z");
    private static final String TIMEZONE = "America/Argentina/Buenos_Aires";
    private static final ZoneId RESOURCE_ZONE = ZoneId.of(TIMEZONE);
    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 21);
    private static final LocalDate MONDAY_PLUS_30 = LocalDate.of(2027, 1, 20);
    private static final List<BookingStatus> ACTIVE_STATUSES =
            List.of(BookingStatus.PENDING, BookingStatus.CONFIRMED);
    private static final List<BookingStatus> ALL_STATUSES =
            List.of(BookingStatus.values());

    @Mock
    private ResourceRepository resourceRepository;

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private PendingBookingExpirationService pendingBookingExpirationService;

    private BookingService service;

    @BeforeEach
    void setUp() {
        service = serviceAt(NOW);
    }

    @Test
    void availabilityReturnsSlotsInUtcAndMarksPendingAndConfirmedSlotsUnavailable() {
        Resource resource = resource(true);
        UUID resourceId = resource.getId();
        Instant mondayRangeStart = Instant.parse("2026-12-21T03:00:00Z");
        Instant mondayRangeEnd = Instant.parse("2026-12-22T03:00:00Z");
        Booking pending = booking(resource, Instant.parse("2026-12-21T12:00:00Z"), BookingStatus.PENDING, "ana@example.com");
        Booking confirmed = booking(resource, Instant.parse("2026-12-21T13:00:00Z"), BookingStatus.CONFIRMED, "luis@example.com");
        when(resourceRepository.findByIdForUpdate(resourceId)).thenReturn(Optional.of(resource));
        when(bookingRepository.findOverlappingByResource(
                resourceId, ACTIVE_STATUSES, mondayRangeStart, mondayRangeEnd))
                .thenReturn(List.of(pending, confirmed));

        AvailabilityResponse response = service.availability(resourceId, MONDAY, MONDAY);

        assertThat(response.resourceId()).isEqualTo(resourceId);
        assertThat(response.from()).isEqualTo(MONDAY);
        assertThat(response.to()).isEqualTo(MONDAY);
        assertThat(response.slots()).containsExactly(
                new SlotAvailabilityResponse(
                        Instant.parse("2026-12-21T12:00:00Z"),
                        Instant.parse("2026-12-21T13:00:00Z"),
                        false),
                new SlotAvailabilityResponse(
                        Instant.parse("2026-12-21T13:00:00Z"),
                        Instant.parse("2026-12-21T14:00:00Z"),
                        false),
                new SlotAvailabilityResponse(
                        Instant.parse("2026-12-21T14:00:00Z"),
                        Instant.parse("2026-12-21T15:00:00Z"),
                        true));

        InOrder inOrder = inOrder(resourceRepository, pendingBookingExpirationService, bookingRepository);
        inOrder.verify(resourceRepository).findByIdForUpdate(resourceId);
        inOrder.verify(pendingBookingExpirationService).expireForResource(resourceId, NOW);
        inOrder.verify(bookingRepository).findOverlappingByResource(
                resourceId, ACTIVE_STATUSES, mondayRangeStart, mondayRangeEnd);

        assertSlotAvailabilityExposesOnlySlotFields();
    }

    @Test
    void availabilityExcludesPastAndCurrentSlotsWithoutFailingOnPastRange() {
        service = serviceAt(Instant.parse("2026-12-21T13:00:00Z"));
        Resource resource = resource(true);
        UUID resourceId = resource.getId();
        LocalDate sunday = LocalDate.of(2026, 12, 20);
        Instant sundayRangeStart = Instant.parse("2026-12-20T03:00:00Z");
        Instant mondayRangeEnd = Instant.parse("2026-12-22T03:00:00Z");
        when(resourceRepository.findByIdForUpdate(resourceId)).thenReturn(Optional.of(resource));
        when(bookingRepository.findOverlappingByResource(
                resourceId, ACTIVE_STATUSES, sundayRangeStart, mondayRangeEnd))
                .thenReturn(List.of());

        AvailabilityResponse response = service.availability(resourceId, sunday, MONDAY);

        assertThat(response.slots()).containsExactly(
                new SlotAvailabilityResponse(
                        Instant.parse("2026-12-21T14:00:00Z"),
                        Instant.parse("2026-12-21T15:00:00Z"),
                        true));
        verify(pendingBookingExpirationService)
                .expireForResource(resourceId, Instant.parse("2026-12-21T13:00:00Z"));
    }

    @Test
    void availabilityReturnsEmptyListWhenRangeOnlyCoversClosedDays() {
        Resource resource = resource(true);
        UUID resourceId = resource.getId();
        LocalDate sunday = LocalDate.of(2026, 12, 20);
        when(resourceRepository.findByIdForUpdate(resourceId)).thenReturn(Optional.of(resource));
        when(bookingRepository.findOverlappingByResource(
                resourceId,
                ACTIVE_STATUSES,
                Instant.parse("2026-12-20T03:00:00Z"),
                Instant.parse("2026-12-21T03:00:00Z")))
                .thenReturn(List.of());

        AvailabilityResponse response = service.availability(resourceId, sunday, sunday);

        assertThat(response.slots()).isEmpty();
    }

    @Test
    void availabilityTreatsAdjacentBookingsAsNonOverlapping() {
        Resource resource = resource(true);
        UUID resourceId = resource.getId();
        Booking before = booking(
                resource, Instant.parse("2026-12-21T12:00:00Z"), BookingStatus.CONFIRMED, "ana@example.com");
        Booking after = booking(
                resource, Instant.parse("2026-12-21T14:00:00Z"), BookingStatus.CONFIRMED, "luis@example.com");
        when(resourceRepository.findByIdForUpdate(resourceId)).thenReturn(Optional.of(resource));
        when(bookingRepository.findOverlappingByResource(
                resourceId,
                ACTIVE_STATUSES,
                Instant.parse("2026-12-21T03:00:00Z"),
                Instant.parse("2026-12-22T03:00:00Z")))
                .thenReturn(List.of(before, after));

        AvailabilityResponse response = service.availability(resourceId, MONDAY, MONDAY);

        assertThat(response.slots()).containsExactly(
                new SlotAvailabilityResponse(
                        Instant.parse("2026-12-21T12:00:00Z"),
                        Instant.parse("2026-12-21T13:00:00Z"),
                        false),
                new SlotAvailabilityResponse(
                        Instant.parse("2026-12-21T13:00:00Z"),
                        Instant.parse("2026-12-21T14:00:00Z"),
                        true),
                new SlotAvailabilityResponse(
                        Instant.parse("2026-12-21T14:00:00Z"),
                        Instant.parse("2026-12-21T15:00:00Z"),
                        false));
    }

    @Test
    void availabilityAcceptsRangeOfExactlyThirtyDaysInclusive() {
        Resource resource = resource(true);
        UUID resourceId = resource.getId();
        when(resourceRepository.findByIdForUpdate(resourceId)).thenReturn(Optional.of(resource));
        when(bookingRepository.findOverlappingByResource(
                resourceId,
                ACTIVE_STATUSES,
                Instant.parse("2026-12-21T03:00:00Z"),
                Instant.parse("2027-01-21T03:00:00Z")))
                .thenReturn(List.of());

        AvailabilityResponse response = service.availability(resourceId, MONDAY, MONDAY_PLUS_30);

        assertThat(response.slots()).hasSize(15);
        verify(pendingBookingExpirationService).expireForResource(resourceId, NOW);
    }

    @Test
    void availabilityIncludesSlotsExactlyAtResourceLocalWindowBoundaries() {
        Resource resource = resource(true, 30, 0);
        UUID resourceId = resource.getId();
        when(resourceRepository.findByIdForUpdate(resourceId)).thenReturn(Optional.of(resource));
        when(bookingRepository.findOverlappingByResource(
                resourceId,
                ACTIVE_STATUSES,
                Instant.parse("2026-12-21T03:00:00Z"),
                Instant.parse("2026-12-22T03:00:00Z")))
                .thenReturn(List.of());

        AvailabilityResponse response = service.availability(resourceId, MONDAY, MONDAY);

        assertThat(response.slots()).hasSize(6);
        assertThat(response.slots().getFirst()).isEqualTo(new SlotAvailabilityResponse(
                Instant.parse("2026-12-21T12:00:00Z"),
                Instant.parse("2026-12-21T12:30:00Z"),
                true));
        assertThat(response.slots().getLast()).isEqualTo(new SlotAvailabilityResponse(
                Instant.parse("2026-12-21T14:30:00Z"),
                Instant.parse("2026-12-21T15:00:00Z"),
                true));
    }

    @Test
    void availabilityThrowsNotFoundWhenResourceDoesNotExist() {
        UUID resourceId = UUID.randomUUID();
        when(resourceRepository.findByIdForUpdate(resourceId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.availability(resourceId, MONDAY, MONDAY))
                .isInstanceOfSatisfying(ResourceNotFoundException.class, exception -> {
                    assertThat(exception.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
                });
        verifyNoInteractions(pendingBookingExpirationService, bookingRepository);
    }

    @Test
    void availabilityThrowsConflictWhenResourceIsInactive() {
        Resource resource = resource(false);
        UUID resourceId = resource.getId();
        when(resourceRepository.findByIdForUpdate(resourceId)).thenReturn(Optional.of(resource));

        assertThatThrownBy(() -> service.availability(resourceId, MONDAY, MONDAY))
                .isInstanceOfSatisfying(ResourceInactiveException.class, exception -> {
                    assertThat(exception.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.RESOURCE_INACTIVE);
                });
        verifyNoInteractions(pendingBookingExpirationService, bookingRepository);
    }

    @Test
    void availabilityRejectsRangeWhereToIsBeforeFrom() {
        Resource resource = resource(true);
        UUID resourceId = resource.getId();
        when(resourceRepository.findByIdForUpdate(resourceId)).thenReturn(Optional.of(resource));

        assertThatThrownBy(() -> service.availability(resourceId, LocalDate.of(2026, 12, 22), MONDAY))
                .isInstanceOfSatisfying(InvalidDateRangeException.class, exception -> {
                    assertThat(exception.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.INVALID_DATE_RANGE);
                    assertThat(exception.getErrors())
                            .extracting(violation -> violation.field())
                            .containsExactly("from", "to");
                });
        verifyNoInteractions(pendingBookingExpirationService, bookingRepository);
    }

    @Test
    void availabilityRejectsRangeLongerThanThirtyDays() {
        Resource resource = resource(true);
        UUID resourceId = resource.getId();
        when(resourceRepository.findByIdForUpdate(resourceId)).thenReturn(Optional.of(resource));

        assertThatThrownBy(() -> service.availability(resourceId, MONDAY, LocalDate.of(2027, 1, 21)))
                .isInstanceOfSatisfying(InvalidDateRangeException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.INVALID_DATE_RANGE));
        verifyNoInteractions(pendingBookingExpirationService, bookingRepository);
    }

    @Test
    void listByResourceReturnsMappedBookingsInStableOrderIncludingAllStatuses() {
        Resource resource = resource(true);
        UUID resourceId = resource.getId();
        Booking pending = booking(
                resource, Instant.parse("2026-12-21T12:00:00Z"), BookingStatus.PENDING, "ana@example.com");
        Booking confirmed = booking(
                resource, Instant.parse("2026-12-21T13:00:00Z"), BookingStatus.CONFIRMED, "luis@example.com");
        Booking cancelled = booking(
                resource, Instant.parse("2026-12-21T14:00:00Z"), BookingStatus.CANCELLED, "carla@example.com");
        Booking expired = booking(
                resource, Instant.parse("2026-12-21T15:00:00Z"), BookingStatus.EXPIRED, "diego@example.com");
        List<Booking> stored = List.of(pending, confirmed, cancelled, expired);
        when(resourceRepository.findByIdForUpdate(resourceId)).thenReturn(Optional.of(resource));
        when(bookingRepository.findOverlappingByResource(
                resourceId,
                ALL_STATUSES,
                Instant.parse("2026-12-21T03:00:00Z"),
                Instant.parse("2026-12-22T03:00:00Z")))
                .thenReturn(stored);

        List<BookingResponse> result = service.listByResource(resourceId, MONDAY, MONDAY);

        assertThat(result).containsExactly(
                BookingMapper.toResponse(pending),
                BookingMapper.toResponse(confirmed),
                BookingMapper.toResponse(cancelled),
                BookingMapper.toResponse(expired));
        assertThat(result).extracting(BookingResponse::status).containsExactly(
                BookingStatus.PENDING,
                BookingStatus.CONFIRMED,
                BookingStatus.CANCELLED,
                BookingStatus.EXPIRED);
        assertThat(result.getFirst().clientName()).isEqualTo("Ana Pérez");
        assertThat(result.getFirst().email()).isEqualTo("ana@example.com");
        assertThat(result.getFirst().phone()).isEqualTo("+5491112345678");
        assertThat(result.getFirst().note()).isEqualTo("Primera visita");

        InOrder inOrder = inOrder(resourceRepository, pendingBookingExpirationService, bookingRepository);
        inOrder.verify(resourceRepository).findByIdForUpdate(resourceId);
        inOrder.verify(pendingBookingExpirationService).expireForResource(resourceId, NOW);
        inOrder.verify(bookingRepository).findOverlappingByResource(
                resourceId,
                ALL_STATUSES,
                Instant.parse("2026-12-21T03:00:00Z"),
                Instant.parse("2026-12-22T03:00:00Z"));

        assertBookingResponseExposesOnlyContractFields();
    }

    @Test
    void listByResourceAllowsInactiveResourceForAudit() {
        Resource resource = resource(false);
        UUID resourceId = resource.getId();
        Booking cancelled = booking(
                resource, Instant.parse("2026-12-21T15:00:00Z"), BookingStatus.CANCELLED, "diego@example.com");
        when(resourceRepository.findByIdForUpdate(resourceId)).thenReturn(Optional.of(resource));
        when(bookingRepository.findOverlappingByResource(
                resourceId,
                ALL_STATUSES,
                Instant.parse("2026-12-21T03:00:00Z"),
                Instant.parse("2026-12-22T03:00:00Z")))
                .thenReturn(List.of(cancelled));

        List<BookingResponse> result = service.listByResource(resourceId, MONDAY, MONDAY);

        assertThat(result).containsExactly(BookingMapper.toResponse(cancelled));
        verify(pendingBookingExpirationService).expireForResource(resourceId, NOW);
    }

    @Test
    void listByResourceThrowsNotFoundWhenResourceDoesNotExist() {
        UUID resourceId = UUID.randomUUID();
        when(resourceRepository.findByIdForUpdate(resourceId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.listByResource(resourceId, MONDAY, MONDAY))
                .isInstanceOfSatisfying(ResourceNotFoundException.class, exception -> {
                    assertThat(exception.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
                });
        verifyNoInteractions(pendingBookingExpirationService, bookingRepository);
    }

    @Test
    void listByResourceRejectsRangeWhereToIsBeforeFrom() {
        Resource resource = resource(true);
        UUID resourceId = resource.getId();
        when(resourceRepository.findByIdForUpdate(resourceId)).thenReturn(Optional.of(resource));

        assertThatThrownBy(() -> service.listByResource(
                resourceId, LocalDate.of(2026, 12, 22), MONDAY))
                .isInstanceOf(InvalidDateRangeException.class);
        verifyNoInteractions(pendingBookingExpirationService, bookingRepository);
    }

    @Test
    void listByResourceRejectsRangeLongerThanThirtyDays() {
        Resource resource = resource(true);
        UUID resourceId = resource.getId();
        when(resourceRepository.findByIdForUpdate(resourceId)).thenReturn(Optional.of(resource));

        assertThatThrownBy(() -> service.listByResource(
                resourceId, MONDAY, LocalDate.of(2027, 1, 21)))
                .isInstanceOf(InvalidDateRangeException.class);
        verifyNoInteractions(pendingBookingExpirationService, bookingRepository);
    }

    @Test
    void listByResourceReturnsEmptyListWhenThereAreNoBookings() {
        Resource resource = resource(true);
        UUID resourceId = resource.getId();
        when(resourceRepository.findByIdForUpdate(resourceId)).thenReturn(Optional.of(resource));
        when(bookingRepository.findOverlappingByResource(
                resourceId,
                ALL_STATUSES,
                Instant.parse("2026-12-21T03:00:00Z"),
                Instant.parse("2026-12-22T03:00:00Z")))
                .thenReturn(List.of());

        List<BookingResponse> result = service.listByResource(resourceId, MONDAY, MONDAY);

        assertThat(result).isEmpty();
    }

    private BookingService serviceAt(Instant instant) {
        return new BookingService(
                resourceRepository,
                bookingRepository,
                pendingBookingExpirationService,
                Clock.fixed(instant, ZoneOffset.UTC));
    }

    private static Resource resource(boolean active) {
        return resource(active, 60, 0);
    }

    private static Resource resource(boolean active, int slotDurationMinutes, int bufferMinutes) {
        Resource resource = new Resource(
                "Cancha 1",
                "cancha 1",
                ResourceType.COURT,
                10,
                "Sede Norte",
                "Cancha de fútbol 5",
                TIMEZONE,
                slotDurationMinutes,
                bufferMinutes,
                List.of(new ScheduleWindow(
                        DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(12, 0))),
                NOW.minus(Duration.ofDays(1)));
        if (!active) {
            resource.deactivate(NOW.minus(Duration.ofHours(1)));
        }
        return resource;
    }

    private static Booking booking(
            Resource resource,
            Instant startAt,
            BookingStatus status,
            String email) {
        Instant createdAt = NOW.minus(Duration.ofMinutes(10));
        Booking booking = new Booking(
                resource,
                startAt,
                startAt.plus(Duration.ofHours(1)),
                "Ana Pérez",
                email,
                email.toLowerCase(Locale.ROOT),
                "+5491112345678",
                "Primera visita",
                Duration.ofMinutes(5),
                createdAt);
        switch (status) {
            case PENDING -> {
            }
            case CONFIRMED -> booking.confirm(createdAt.plusSeconds(30));
            case CANCELLED -> booking.cancel(createdAt.plusSeconds(30));
            case EXPIRED -> booking.expire(createdAt.plusSeconds(30));
        }
        return booking;
    }

    private static void assertSlotAvailabilityExposesOnlySlotFields() {
        List<String> components = Arrays.stream(SlotAvailabilityResponse.class.getRecordComponents())
                .map(component -> component.getName())
                .toList();
        assertThat(components).containsExactly("startAt", "endAt", "available");
        List<String> availabilityComponents = Arrays.stream(AvailabilityResponse.class.getRecordComponents())
                .map(component -> component.getName())
                .toList();
        assertThat(availabilityComponents).containsExactly("resourceId", "from", "to", "slots");
    }

    private static void assertBookingResponseExposesOnlyContractFields() {
        List<String> components = Arrays.stream(BookingResponse.class.getRecordComponents())
                .map(component -> component.getName())
                .toList();
        assertThat(components).containsExactly(
                "id",
                "startAt",
                "endAt",
                "status",
                "clientName",
                "email",
                "phone",
                "note",
                "expiresAt",
                "expiredAt",
                "createdAt",
                "confirmedAt",
                "cancelledAt",
                "reprogrammedAt",
                "previousStartAt",
                "previousEndAt");
    }
}
