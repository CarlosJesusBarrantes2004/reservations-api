package com.reservations.api.resource.service;

import com.reservations.api.booking.domain.BookingStatus;
import com.reservations.api.booking.repository.BookingRepository;
import com.reservations.api.booking.service.PendingBookingExpirationService;
import com.reservations.api.resource.api.dto.CreateResourceRequest;
import com.reservations.api.resource.api.dto.ResourceMapper;
import com.reservations.api.resource.api.dto.ResourceResponse;
import com.reservations.api.resource.api.dto.ResourceSummaryResponse;
import com.reservations.api.resource.domain.DuplicateResourceNameException;
import com.reservations.api.resource.domain.InvalidScheduleException;
import com.reservations.api.resource.domain.Resource;
import com.reservations.api.resource.domain.ResourceHasFutureBookingsException;
import com.reservations.api.resource.domain.ResourceNotFoundException;
import com.reservations.api.resource.domain.ScheduleWindow;
import com.reservations.api.resource.domain.SlotGenerator;
import com.reservations.api.resource.repository.ResourceRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@Service
public class ResourceService {

    private static final List<BookingStatus> BLOCKING_STATUSES = Arrays.stream(BookingStatus.values())
            .filter(BookingStatus::blocksDeactivation)
            .toList();

    private final ResourceRepository resourceRepository;
    private final BookingRepository bookingRepository;
    private final PendingBookingExpirationService pendingBookingExpirationService;
    private final ResourceNameNormalizer nameNormalizer;
    private final Clock clock;

    public ResourceService(
            ResourceRepository resourceRepository,
            BookingRepository bookingRepository,
            PendingBookingExpirationService pendingBookingExpirationService,
            ResourceNameNormalizer nameNormalizer,
            Clock clock) {
        this.resourceRepository = resourceRepository;
        this.bookingRepository = bookingRepository;
        this.pendingBookingExpirationService = pendingBookingExpirationService;
        this.nameNormalizer = nameNormalizer;
        this.clock = clock;
    }

    @Transactional
    public ResourceResponse create(CreateResourceRequest request) {
        String nameNormalized = nameNormalizer.normalize(request.name());
        if (resourceRepository.existsByNameNormalized(nameNormalized)) {
            throw new DuplicateResourceNameException(request.name());
        }

        List<ScheduleWindow> schedule = ResourceMapper.toScheduleWindows(request.schedule());
        ensureSlotFitsEveryOpenDay(
                schedule,
                Duration.ofMinutes(request.slotDurationMinutes()),
                Duration.ofMinutes(request.bufferMinutes()));

        Instant now = clock.instant();
        Resource resource = new Resource(
                request.name(),
                nameNormalized,
                request.type(),
                request.capacity(),
                request.location(),
                request.description(),
                request.timezone(),
                request.slotDurationMinutes(),
                request.bufferMinutes(),
                schedule,
                now);
        try {
            return ResourceMapper.toResponse(resourceRepository.saveAndFlush(resource));
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateResourceNameException(request.name());
        }
    }

    @Transactional(readOnly = true)
    public List<ResourceSummaryResponse> list(boolean includeInactive) {
        List<Resource> resources = includeInactive
                ? resourceRepository.findAllByOrderByNameNormalizedAsc()
                : resourceRepository.findAllByActiveTrueOrderByNameNormalizedAsc();
        return resources.stream()
                .map(ResourceMapper::toSummaryResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public ResourceResponse get(UUID id) {
        return resourceRepository.findById(id)
                .map(ResourceMapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException(id));
    }

    @Transactional
    public ResourceResponse deactivate(UUID id) {
        Instant now = clock.instant();
        Resource resource = resourceRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException(id));
        if (!resource.isActive()) {
            return ResourceMapper.toResponse(resource);
        }
        pendingBookingExpirationService.expireForResource(id, now);
        if (bookingRepository.existsBlockingFuture(id, BLOCKING_STATUSES, now)) {
            throw new ResourceHasFutureBookingsException(id);
        }
        resource.deactivate(now);
        return ResourceMapper.toResponse(resource);
    }

    @Transactional
    public ResourceResponse activate(UUID id) {
        Instant now = clock.instant();
        Resource resource = resourceRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException(id));
        resource.activate(now);
        return ResourceMapper.toResponse(resource);
    }

    private static void ensureSlotFitsEveryOpenDay(
            List<ScheduleWindow> schedule,
            Duration slotDuration,
            Duration buffer) {
        boolean everyDayFits = schedule.stream()
                .allMatch(window -> SlotGenerator.fitsAtLeastOneSlot(window, slotDuration, buffer));
        if (!everyDayFits) {
            throw new InvalidScheduleException(
                    "La duración del turno más el margen no cabe al menos una vez en todos los días de atención.");
        }
    }
}
