package com.reservations.api.booking.service;

import com.reservations.api.booking.api.dto.AvailabilityResponse;
import com.reservations.api.booking.api.dto.BookingMapper;
import com.reservations.api.booking.api.dto.BookingResponse;
import com.reservations.api.booking.api.dto.CreateBookingRequest;
import com.reservations.api.booking.api.dto.SlotAvailabilityResponse;
import com.reservations.api.booking.config.BookingProperties;
import com.reservations.api.booking.domain.Booking;
import com.reservations.api.booking.domain.BookingAlreadyStartedException;
import com.reservations.api.booking.domain.BookingDateRules;
import com.reservations.api.booking.domain.BookingEmailMismatchException;
import com.reservations.api.booking.domain.BookingEventType;
import com.reservations.api.booking.domain.BookingExpiredException;
import com.reservations.api.booking.domain.BookingNotFoundException;
import com.reservations.api.booking.domain.BookingSlotMatcher;
import com.reservations.api.booking.domain.BookingStatus;
import com.reservations.api.booking.domain.InvalidBookingStateException;
import com.reservations.api.booking.domain.InvalidSlotException;
import com.reservations.api.booking.domain.PendingBookingLimitExceededException;
import com.reservations.api.booking.domain.ResourceInactiveException;
import com.reservations.api.booking.domain.SlotSuggestionResolver;
import com.reservations.api.booking.domain.SlotUnavailableException;
import com.reservations.api.booking.repository.BookingRepository;
import com.reservations.api.resource.domain.Resource;
import com.reservations.api.resource.domain.ResourceNotFoundException;
import com.reservations.api.resource.domain.Slot;
import com.reservations.api.resource.domain.SlotGenerator;
import com.reservations.api.resource.repository.ResourceRepository;
import com.reservations.api.shared.error.SuggestedSlot;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
    private final BookingHistoryRecorder bookingHistoryRecorder;
    private final BookingEmailNormalizer emailNormalizer;
    private final BookingProperties bookingProperties;
    private final Clock clock;

    public BookingService(
            ResourceRepository resourceRepository,
            BookingRepository bookingRepository,
            PendingBookingExpirationService pendingBookingExpirationService,
            BookingHistoryRecorder bookingHistoryRecorder,
            BookingEmailNormalizer emailNormalizer,
            BookingProperties bookingProperties,
            Clock clock) {
        this.resourceRepository = resourceRepository;
        this.bookingRepository = bookingRepository;
        this.pendingBookingExpirationService = pendingBookingExpirationService;
        this.bookingHistoryRecorder = bookingHistoryRecorder;
        this.emailNormalizer = emailNormalizer;
        this.bookingProperties = bookingProperties;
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
     * Creates a time-limited PENDING booking for a generated future slot of an active resource.
     * The slot is validated against the resource grid and 31-day window before lazy expiration
     * runs, occupied slots take precedence over the pending-booking-per-email limit, and database
     * unique constraint violations are translated to their domain conflicts.
     */
    @Transactional
    public BookingResponse create(CreateBookingRequest request) {
        Objects.requireNonNull(request, "request must not be null");
        Instant now = clock.instant();
        String emailNormalized = emailNormalizer.normalize(request.email());
        Resource resource = lockResource(request.resourceId());
        if (!resource.isActive()) {
            throw new ResourceInactiveException();
        }

        Instant startAt = request.startAt();
        ZoneId zone = ZoneId.of(resource.getTimezone());
        if (startAt == null
                || !startAt.isAfter(now)
                || !BookingDateRules.withinBookingWindow(startAt, now, zone)
                || BookingSlotMatcher.match(resource, startAt).isEmpty()) {
            throw new InvalidSlotException();
        }
        Instant endAt = startAt.plus(Duration.ofMinutes(resource.getSlotDurationMinutes()));

        UUID resourceId = resource.getId();
        pendingBookingExpirationService.expireForResource(resourceId, now);
        pendingBookingExpirationService.expireForEmail(emailNormalized, now);

        if (bookingRepository.existsOverlappingByResource(
                resourceId, ACTIVE_STATUSES, startAt, endAt)) {
            throw new SlotUnavailableException(resolveSuggestion(resource, startAt, now));
        }
        if (bookingRepository.existsByEmailNormalizedAndStatus(
                emailNormalized, BookingStatus.PENDING)) {
            throw new PendingBookingLimitExceededException();
        }

        Booking booking = new Booking(
                resource,
                startAt,
                endAt,
                request.clientName(),
                request.email(),
                emailNormalized,
                request.phone(),
                request.note(),
                bookingProperties.pendingExpiration(),
                now);
        Booking savedBooking;
        try {
            savedBooking = bookingRepository.saveAndFlush(booking);
        } catch (DataIntegrityViolationException exception) {
            throw translateConstraintViolation(exception);
        }
        bookingHistoryRecorder.record(
                savedBooking, BookingEventType.CREATED, null, now, null, null);
        return BookingMapper.toResponse(savedBooking);
    }

    /**
     * Confirms a PENDING booking owned by the given email, enforcing the resource/booking lock
     * order and lazy expiration before validating ownership, resource state and current status.
     * Confirming an already CONFIRMED booking is idempotent; expired or already started PENDING
     * bookings are guaranteed to be persisted as EXPIRED before returning a conflict.
     */
    @Transactional
    public BookingResponse confirm(UUID bookingId, String email) {
        Objects.requireNonNull(bookingId, "bookingId must not be null");
        UUID resourceId = findResourceId(bookingId);
        Instant now = clock.instant();
        Resource resource = lockResource(resourceId);
        pendingBookingExpirationService.expireForResource(resourceId, now);
        Booking booking = lockBooking(bookingId);
        requireMatchingEmail(booking, email);
        if (!resource.isActive()) {
            throw new ResourceInactiveException();
        }
        return switch (booking.getStatus()) {
            case CONFIRMED -> BookingMapper.toResponse(booking);
            case CANCELLED -> throw new InvalidBookingStateException();
            case EXPIRED -> throw new BookingExpiredException();
            case PENDING -> {
                if (isExpiredOrStarted(booking, now)) {
                    expireAndThrow(booking, now);
                }
                booking.confirm(now);
                bookingHistoryRecorder.record(
                        booking,
                        BookingEventType.CONFIRMED,
                        BookingStatus.PENDING,
                        now,
                        null,
                        null);
                yield BookingMapper.toResponse(booking);
            }
        };
    }

    /**
     * Cancels a PENDING or CONFIRMED booking owned by the given email. Inactive resources do not
     * block cancellation; cancelling an already CANCELLED booking is idempotent. Already started
     * CONFIRMED bookings and expired/started PENDING bookings are rejected, persisting EXPIRED
     * for the latter when lazy expiration has not already done so.
     */
    @Transactional
    public BookingResponse cancel(UUID bookingId, String email) {
        Objects.requireNonNull(bookingId, "bookingId must not be null");
        UUID resourceId = findResourceId(bookingId);
        Instant now = clock.instant();
        lockResource(resourceId);
        pendingBookingExpirationService.expireForResource(resourceId, now);
        Booking booking = lockBooking(bookingId);
        requireMatchingEmail(booking, email);
        return switch (booking.getStatus()) {
            case CANCELLED -> BookingMapper.toResponse(booking);
            case EXPIRED -> throw new BookingExpiredException();
            case PENDING -> {
                if (isExpiredOrStarted(booking, now)) {
                    expireAndThrow(booking, now);
                }
                booking.cancel(now);
                bookingHistoryRecorder.record(
                        booking,
                        BookingEventType.CANCELLED,
                        BookingStatus.PENDING,
                        now,
                        null,
                        null);
                yield BookingMapper.toResponse(booking);
            }
            case CONFIRMED -> {
                if (!booking.getStartAt().isAfter(now)) {
                    throw new BookingAlreadyStartedException();
                }
                booking.cancel(now);
                bookingHistoryRecorder.record(
                        booking,
                        BookingEventType.CANCELLED,
                        BookingStatus.CONFIRMED,
                        now,
                        null,
                        null);
                yield BookingMapper.toResponse(booking);
            }
        };
    }

    /**
     * Atomically moves a future CONFIRMED booking to another generated future slot of the same
     * resource. Ownership, resource state, current slot start and current status are validated
     * before the destination slot is checked; moving to the current slot is idempotent. Database
     * unique constraint violations are translated and propagated so the transaction rolls back
     * leaving the original slot untouched.
     */
    @Transactional
    public BookingResponse reschedule(UUID bookingId, Instant startAt, String email) {
        Objects.requireNonNull(bookingId, "bookingId must not be null");
        UUID resourceId = findResourceId(bookingId);
        Instant now = clock.instant();
        Resource resource = lockResource(resourceId);
        pendingBookingExpirationService.expireForResource(resourceId, now);
        Booking booking = lockBooking(bookingId);
        requireMatchingEmail(booking, email);
        if (!resource.isActive()) {
            throw new ResourceInactiveException();
        }
        if (booking.getStatus() != BookingStatus.CONFIRMED) {
            throw new InvalidBookingStateException();
        }
        if (!booking.getStartAt().isAfter(now)) {
            throw new BookingAlreadyStartedException();
        }
        ZoneId zone = ZoneId.of(resource.getTimezone());
        if (startAt == null
                || !startAt.isAfter(now)
                || !BookingDateRules.withinBookingWindow(startAt, now, zone)
                || BookingSlotMatcher.match(resource, startAt).isEmpty()) {
            throw new InvalidSlotException();
        }
        if (startAt.equals(booking.getStartAt())) {
            return BookingMapper.toResponse(booking);
        }
        Instant endAt = startAt.plus(Duration.ofMinutes(resource.getSlotDurationMinutes()));
        if (bookingRepository.existsOverlappingByResourceExcludingId(
                resourceId, ACTIVE_STATUSES, startAt, endAt, bookingId)) {
            throw new SlotUnavailableException(resolveSuggestion(resource, startAt, now));
        }
        Instant previousStartAt = booking.getStartAt();
        Instant previousEndAt = booking.getEndAt();
        booking.reschedule(startAt, endAt, now);
        Booking savedBooking;
        try {
            savedBooking = bookingRepository.saveAndFlush(booking);
        } catch (DataIntegrityViolationException exception) {
            throw translateConstraintViolation(exception);
        }
        bookingHistoryRecorder.record(
                savedBooking,
                BookingEventType.RESCHEDULED,
                BookingStatus.CONFIRMED,
                now,
                previousStartAt,
                previousEndAt);
        return BookingMapper.toResponse(savedBooking);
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

    private UUID findResourceId(UUID bookingId) {
        return bookingRepository.findResourceIdById(bookingId)
                .orElseThrow(() -> new BookingNotFoundException(bookingId));
    }

    private Booking lockBooking(UUID bookingId) {
        return bookingRepository.findByIdForUpdate(bookingId)
                .orElseThrow(() -> new BookingNotFoundException(bookingId));
    }

    private void requireMatchingEmail(Booking booking, String email) {
        String emailNormalized = emailNormalizer.normalize(email);
        if (!booking.getEmailNormalized().equals(emailNormalized)) {
            throw new BookingEmailMismatchException();
        }
    }

    private static boolean isExpiredOrStarted(Booking booking, Instant now) {
        return !booking.getExpiresAt().isAfter(now) || !booking.getStartAt().isAfter(now);
    }

    private void expireAndThrow(Booking booking, Instant now) {
        booking.expire(now);
        bookingRepository.saveAndFlush(booking);
        throw new BookingExpiredException();
    }

    private SuggestedSlot resolveSuggestion(Resource resource, Instant startAt, Instant now) {
        ZoneId zone = ZoneId.of(resource.getTimezone());
        LocalDate localDate = startAt.atZone(zone).toLocalDate();
        List<Slot> occupied = bookingRepository.findOverlappingByResource(
                        resource.getId(),
                        ACTIVE_STATUSES,
                        localDate.atStartOfDay(zone).toInstant(),
                        localDate.plusDays(1).atStartOfDay(zone).toInstant())
                .stream()
                .map(booking -> new Slot(booking.getStartAt(), booking.getEndAt()))
                .toList();
        return SlotSuggestionResolver.resolve(resource, startAt, now, occupied).orElse(null);
    }

    private static RuntimeException translateConstraintViolation(DataIntegrityViolationException exception) {
        if (mentionsConstraint(exception, "ux_bookings_pending_email_key")) {
            return new PendingBookingLimitExceededException();
        }
        if (mentionsConstraint(exception, "ux_bookings_occupancy_key")) {
            return new SlotUnavailableException();
        }
        return exception;
    }

    private static boolean mentionsConstraint(Throwable exception, String constraintName) {
        String expected = constraintName.toLowerCase(Locale.ROOT);
        Throwable current = exception;
        while (current != null) {
            String message = current.getMessage();
            if (message != null && message.toLowerCase(Locale.ROOT).contains(expected)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private static boolean overlaps(Slot slot, Booking booking) {
        return slot.startAt().isBefore(booking.getEndAt())
                && slot.endAt().isAfter(booking.getStartAt());
    }
}
