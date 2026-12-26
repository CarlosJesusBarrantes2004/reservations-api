package com.reservations.api.resource.service;

import com.reservations.api.booking.domain.BookingStatus;
import com.reservations.api.booking.repository.BookingRepository;
import com.reservations.api.booking.service.PendingBookingExpirationService;
import com.reservations.api.resource.api.dto.CreateResourceRequest;
import com.reservations.api.resource.api.dto.ResourceResponse;
import com.reservations.api.resource.api.dto.ResourceSummaryResponse;
import com.reservations.api.resource.api.dto.ScheduleWindowRequest;
import com.reservations.api.resource.domain.DuplicateResourceNameException;
import com.reservations.api.resource.domain.InvalidScheduleException;
import com.reservations.api.resource.domain.Resource;
import com.reservations.api.resource.domain.ResourceHasFutureBookingsException;
import com.reservations.api.resource.domain.ResourceNotFoundException;
import com.reservations.api.resource.domain.ResourceType;
import com.reservations.api.resource.domain.ScheduleWindow;
import com.reservations.api.resource.repository.ResourceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ResourceServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-19T12:00:00Z");
    private static final Instant PAST = NOW.minusSeconds(3600);
    private static final UUID RESOURCE_ID = UUID.fromString("0b0c5c1e-8f0a-4d6e-9a77-1b2c3d4e5f60");
    private static final String TIMEZONE = "America/Argentina/Buenos_Aires";
    private static final ScheduleWindow MONDAY_WINDOW = new ScheduleWindow(
            DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(18, 0));

    @Mock
    private ResourceRepository resourceRepository;

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private PendingBookingExpirationService pendingBookingExpirationService;

    private ResourceService service;

    @BeforeEach
    void setUp() {
        service = new ResourceService(
                resourceRepository,
                bookingRepository,
                pendingBookingExpirationService,
                new ResourceNameNormalizer(),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void createStoresActiveResourceUsingNormalizedNameAndClock() {
        when(resourceRepository.existsByNameNormalized("cancha 1")).thenReturn(false);
        when(resourceRepository.saveAndFlush(any(Resource.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ResourceResponse response = service.create(request("  Cancha 1  ", 60, 10, List.of(mondayWindow())));

        ArgumentCaptor<Resource> captor = ArgumentCaptor.forClass(Resource.class);
        verify(resourceRepository).saveAndFlush(captor.capture());
        Resource saved = captor.getValue();
        assertThat(saved.isActive()).isTrue();
        assertThat(saved.getCreatedAt()).isEqualTo(NOW);
        assertThat(saved.getUpdatedAt()).isEqualTo(NOW);
        assertThat(saved.getName()).isEqualTo("Cancha 1");
        assertThat(saved.getNameNormalized()).isEqualTo("cancha 1");
        assertThat(response.id()).isEqualTo(saved.getId());
        assertThat(response.active()).isTrue();
        assertThat(response.createdAt()).isEqualTo(NOW);
        assertThat(response.schedule()).hasSize(1);
        verifyNoInteractions(pendingBookingExpirationService);
    }

    @Test
    void createRejectsDuplicateNameBeforeSaving() {
        when(resourceRepository.existsByNameNormalized("cancha 1")).thenReturn(true);

        assertThatThrownBy(() -> service.create(request("Cancha 1", 60, 10, List.of(mondayWindow()))))
                .isInstanceOf(DuplicateResourceNameException.class);

        verify(resourceRepository, never()).saveAndFlush(any());
    }

    @Test
    void createTranslatesUniqueConstraintViolationToDuplicateName() {
        when(resourceRepository.existsByNameNormalized("cancha 1")).thenReturn(false);
        when(resourceRepository.saveAndFlush(any(Resource.class)))
                .thenThrow(new DataIntegrityViolationException("ux_resources_name_normalized"));

        assertThatThrownBy(() -> service.create(request("Cancha 1", 60, 10, List.of(mondayWindow()))))
                .isInstanceOf(DuplicateResourceNameException.class);
    }

    @Test
    void createRejectsScheduleWhereSlotAndBufferDoNotFit() {
        ScheduleWindowRequest narrowDay = new ScheduleWindowRequest(
                DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(10, 0));
        when(resourceRepository.existsByNameNormalized("cancha 1")).thenReturn(false);

        assertThatThrownBy(() -> service.create(request("Cancha 1", 60, 10, List.of(narrowDay))))
                .isInstanceOf(InvalidScheduleException.class);

        verify(resourceRepository, never()).saveAndFlush(any());
    }

    @Test
    void createAcceptsSlotThatFitsWindowExactly() {
        ScheduleWindowRequest exactDay = new ScheduleWindowRequest(
                DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(10, 0));
        when(resourceRepository.existsByNameNormalized("cancha 1")).thenReturn(false);
        when(resourceRepository.saveAndFlush(any(Resource.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ResourceResponse response = service.create(request("Cancha 1", 60, 0, List.of(exactDay)));

        assertThat(response.active()).isTrue();
    }

    @Test
    void listWithoutFilterQueriesOnlyActiveResources() {
        Resource active = resource("Cancha 1", "cancha 1");
        when(resourceRepository.findAllByActiveTrueOrderByNameNormalizedAsc()).thenReturn(List.of(active));

        List<ResourceSummaryResponse> result = service.list(false);

        assertThat(result).extracting(ResourceSummaryResponse::id).containsExactly(active.getId());
        verify(resourceRepository).findAllByActiveTrueOrderByNameNormalizedAsc();
        verify(resourceRepository, never()).findAllByOrderByNameNormalizedAsc();
    }

    @Test
    void listWithFilterIncludesInactiveResources() {
        Resource active = resource("Cancha 1", "cancha 1");
        Resource inactive = resource("Cancha 2", "cancha 2");
        inactive.deactivate(PAST);
        when(resourceRepository.findAllByOrderByNameNormalizedAsc()).thenReturn(List.of(active, inactive));

        List<ResourceSummaryResponse> result = service.list(true);

        assertThat(result).extracting(ResourceSummaryResponse::id)
                .containsExactly(active.getId(), inactive.getId());
        assertThat(result).extracting(ResourceSummaryResponse::active)
                .containsExactly(true, false);
        verify(resourceRepository).findAllByOrderByNameNormalizedAsc();
        verify(resourceRepository, never()).findAllByActiveTrueOrderByNameNormalizedAsc();
    }

    @Test
    void getReturnsInactiveResource() {
        Resource inactive = resource("Cancha 1", "cancha 1");
        inactive.deactivate(PAST);
        when(resourceRepository.findById(RESOURCE_ID)).thenReturn(Optional.of(inactive));

        ResourceResponse response = service.get(RESOURCE_ID);

        assertThat(response.active()).isFalse();
        assertThat(response.deactivatedAt()).isEqualTo(PAST);
    }

    @Test
    void getThrowsWhenResourceDoesNotExist() {
        when(resourceRepository.findById(RESOURCE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(RESOURCE_ID))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void deactivateWithoutFutureBookingsMarksResourceInactive() {
        Resource resource = resource("Cancha 1", "cancha 1");
        when(resourceRepository.findByIdForUpdate(RESOURCE_ID)).thenReturn(Optional.of(resource));
        when(bookingRepository.existsBlockingFuture(
                RESOURCE_ID, List.of(BookingStatus.PENDING, BookingStatus.CONFIRMED), NOW))
                .thenReturn(false);

        ResourceResponse response = service.deactivate(RESOURCE_ID);

        assertThat(response.active()).isFalse();
        assertThat(response.deactivatedAt()).isEqualTo(NOW);
        assertThat(response.updatedAt()).isEqualTo(NOW);
        assertThat(resource.isActive()).isFalse();
        verify(resourceRepository).findByIdForUpdate(RESOURCE_ID);
        InOrder inOrder = inOrder(pendingBookingExpirationService, bookingRepository);
        inOrder.verify(pendingBookingExpirationService).expireForResource(RESOURCE_ID, NOW);
        inOrder.verify(bookingRepository).existsBlockingFuture(
                RESOURCE_ID, List.of(BookingStatus.PENDING, BookingStatus.CONFIRMED), NOW);
        verify(resourceRepository, never()).save(any());
        verify(resourceRepository, never()).saveAndFlush(any());
    }

    @Test
    void deactivateWithFutureBookingsThrowsAndKeepsStateUntouched() {
        Resource resource = resource("Cancha 1", "cancha 1");
        when(resourceRepository.findByIdForUpdate(RESOURCE_ID)).thenReturn(Optional.of(resource));
        when(bookingRepository.existsBlockingFuture(
                RESOURCE_ID, List.of(BookingStatus.PENDING, BookingStatus.CONFIRMED), NOW))
                .thenReturn(true);

        assertThatThrownBy(() -> service.deactivate(RESOURCE_ID))
                .isInstanceOf(ResourceHasFutureBookingsException.class);

        assertThat(resource.isActive()).isTrue();
        assertThat(resource.getDeactivatedAt()).isNull();
        InOrder inOrder = inOrder(pendingBookingExpirationService, bookingRepository);
        inOrder.verify(pendingBookingExpirationService).expireForResource(RESOURCE_ID, NOW);
        inOrder.verify(bookingRepository).existsBlockingFuture(
                RESOURCE_ID, List.of(BookingStatus.PENDING, BookingStatus.CONFIRMED), NOW);
        verify(resourceRepository, never()).save(any());
    }

    @Test
    void deactivateAlreadyInactiveResourceIsIdempotent() {
        Resource resource = resource("Cancha 1", "cancha 1");
        resource.deactivate(PAST);
        when(resourceRepository.findByIdForUpdate(RESOURCE_ID)).thenReturn(Optional.of(resource));

        ResourceResponse response = service.deactivate(RESOURCE_ID);

        assertThat(response.active()).isFalse();
        assertThat(response.deactivatedAt()).isEqualTo(PAST);
        verifyNoInteractions(bookingRepository, pendingBookingExpirationService);
        verify(resourceRepository, never()).save(any());
    }

    @Test
    void deactivateThrowsWhenResourceDoesNotExist() {
        when(resourceRepository.findByIdForUpdate(RESOURCE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.deactivate(RESOURCE_ID))
                .isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(bookingRepository, pendingBookingExpirationService);
    }

    @Test
    void activateInactiveResourceMarksItActive() {
        Resource resource = resource("Cancha 1", "cancha 1");
        resource.deactivate(PAST);
        when(resourceRepository.findByIdForUpdate(RESOURCE_ID)).thenReturn(Optional.of(resource));

        ResourceResponse response = service.activate(RESOURCE_ID);

        assertThat(response.active()).isTrue();
        assertThat(response.activatedAt()).isEqualTo(NOW);
        assertThat(resource.isActive()).isTrue();
        verify(resourceRepository).findByIdForUpdate(RESOURCE_ID);
        verifyNoInteractions(pendingBookingExpirationService);
    }

    @Test
    void activateAlreadyActiveResourceIsIdempotent() {
        Resource resource = resource("Cancha 1", "cancha 1");
        when(resourceRepository.findByIdForUpdate(RESOURCE_ID)).thenReturn(Optional.of(resource));

        ResourceResponse response = service.activate(RESOURCE_ID);

        assertThat(response.active()).isTrue();
        assertThat(response.activatedAt()).isNull();
        assertThat(resource.getUpdatedAt()).isEqualTo(NOW);
        verify(resourceRepository, never()).save(any());
    }

    @Test
    void activateThrowsWhenResourceDoesNotExist() {
        when(resourceRepository.findByIdForUpdate(RESOURCE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.activate(RESOURCE_ID))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private static Resource resource(String name, String nameNormalized) {
        return new Resource(
                name,
                nameNormalized,
                ResourceType.COURT,
                10,
                "Sede Norte",
                "Cancha de fútbol 5",
                TIMEZONE,
                60,
                10,
                List.of(MONDAY_WINDOW),
                NOW);
    }

    private static ScheduleWindowRequest mondayWindow() {
        return new ScheduleWindowRequest(
                DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(18, 0));
    }

    private static CreateResourceRequest request(
            String name,
            int slotDurationMinutes,
            int bufferMinutes,
            List<ScheduleWindowRequest> schedule) {
        return new CreateResourceRequest(
                name,
                ResourceType.COURT,
                10,
                "Sede Norte",
                "Cancha de fútbol 5",
                TIMEZONE,
                slotDurationMinutes,
                bufferMinutes,
                schedule);
    }
}
