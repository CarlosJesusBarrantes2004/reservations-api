package com.reservations.api.booking.service;

import com.reservations.api.booking.api.dto.AvailabilityResponse;
import com.reservations.api.booking.api.dto.BookingMapper;
import com.reservations.api.booking.api.dto.BookingResponse;
import com.reservations.api.booking.api.dto.SlotAvailabilityResponse;
import com.reservations.api.booking.domain.Booking;
import com.reservations.api.booking.domain.BookingDateRules;
import com.reservations.api.booking.domain.BookingStatus;
import com.reservations.api.booking.domain.ResourceInactiveException;
import com.reservations.api.booking.repository.BookingRepository;
import com.reservations.api.resource.domain.Resource;
import com.reservations.api.resource.domain.ResourceNotFoundException;
import com.reservations.api.resource.domain.Slot;
import com.reservations.api.resource.domain.SlotGenerator;
import com.reservations.api.resource.repository.ResourceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class BookingService {

    private static final List<BookingStatus> ACTIVE_STATUSES =
            List.of(BookingStatus.PENDING, BookingStatus.CONFIRMED);
    private static final List<BookingStatus> ALL_STATUSES =
            List.of(BookingStatus.values());

    private final ResourceRepository resourceRepository;
    private final BookingRepository bookingRepository;
    private final PendingBookingExpirationService pendingBookingExpirationService;
    private final Clock clock;

    public BookingService(
            ResourceRepository resourceRepository,
            BookingRepository bookingRepository,
            PendingBookingExpirationService pendingBookingExpirationService,
            Clock clock) {
        this.resourceRepository = resourceRepository;
        this.bookingRepository = bookingRepository;
        this.pendingBookingExpirationService = pendingBookingExpirationService;
        this.clock = clock;
    }

    /**
     * Computes slot availability for an active resource in the requested local date range. Slots
     * are derived from the resource configuration and expressed in UTC, excluding slots whose
     * start is not strictly after {@code now} and never exposing occupant data.
     */
    @Transactional
    public AvailabilityResponse availability(UUID resourceId, LocalDate from, LocalDate to) {
        Objects.requireNonNull(resourceId, "resourceId must not be null");
        Resource resource = lockResource(resourceId);
        if (!resource.isActive()) {
            throw new ResourceInactiveException();
        }
        BookingDateRules.validateRange(from, to);
        Instant now = clock.instant();
        pendingBookingExpirationService.expireForResource(resourceId, now);

        ZoneId zone = ZoneId.of(resource.getTimezone());
        List<Booking> activeBookings = bookingRepository.findOverlappingByResource(
                resourceId,
                ACTIVE_STATUSES,
                from.atStartOfDay(zone).toInstant(),
                to.plusDays(1).atStartOfDay(zone).toInstant());

        Duration slotDuration = Duration.ofMinutes(resource.getSlotDurationMinutes());
        Duration buffer = Duration.ofMinutes(resource.getBufferMinutes());
        List<SlotAvailabilityResponse> slots = new ArrayList<>();
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            for (Slot slot : SlotGenerator.generate(
                    true, resource.getSchedule(), zone, slotDuration, buffer, day)) {
                if (!slot.startAt().isAfter(now)) {
                    continue;
                }
                boolean available = activeBookings.stream()
                        .noneMatch(booking -> overlaps(slot, booking));
                slots.add(new SlotAvailabilityResponse(slot.startAt(), slot.endAt(), available));
            }
        }
        return new AvailabilityResponse(resourceId, from, to, List.copyOf(slots));
    }

    /**
     * Lists every booking of a resource overlapping the requested local date range, ordered as
     * returned by the repository, after lazily expiring due PENDING bookings. Inactive resources
     * remain listable for audit purposes.
     */
    @Transactional
    public List<BookingResponse> listByResource(UUID resourceId, LocalDate from, LocalDate to) {
        Objects.requireNonNull(resourceId, "resourceId must not be null");
        Resource resource = lockResource(resourceId);
        BookingDateRules.validateRange(from, to);
        Instant now = clock.instant();
        pendingBookingExpirationService.expireForResource(resourceId, now);

        ZoneId zone = ZoneId.of(resource.getTimezone());
        return bookingRepository.findOverlappingByResource(
                        resourceId,
                        ALL_STATUSES,
                        from.atStartOfDay(zone).toInstant(),
                        to.plusDays(1).atStartOfDay(zone).toInstant())
                .stream()
                .map(BookingMapper::toResponse)
                .toList();
    }

    private Resource lockResource(UUID resourceId) {
        return resourceRepository.findByIdForUpdate(resourceId)
                .orElseThrow(() -> new ResourceNotFoundException(resourceId));
    }

    private static boolean overlaps(Slot slot, Booking booking) {
        return slot.startAt().isBefore(booking.getEndAt())
                && slot.endAt().isAfter(booking.getStartAt());
    }
}
