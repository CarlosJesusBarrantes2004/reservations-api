package com.reservations.api.booking.api;

import com.reservations.api.booking.api.dto.AvailabilityResponse;
import com.reservations.api.booking.api.dto.BookingEventResponse;
import com.reservations.api.booking.api.dto.BookingResponse;
import com.reservations.api.booking.api.dto.CreateBookingRequest;
import com.reservations.api.booking.api.dto.SlotAvailabilityResponse;
import com.reservations.api.booking.domain.BookingAlreadyStartedException;
import com.reservations.api.booking.domain.BookingEmailMismatchException;
import com.reservations.api.booking.domain.BookingEventType;
import com.reservations.api.booking.domain.BookingExpiredException;
import com.reservations.api.booking.domain.BookingNotFoundException;
import com.reservations.api.booking.domain.BookingStatus;
import com.reservations.api.booking.domain.InvalidBookingStateException;
import com.reservations.api.booking.domain.InvalidDateRangeException;
import com.reservations.api.booking.domain.InvalidSlotException;
import com.reservations.api.booking.domain.PendingBookingLimitExceededException;
import com.reservations.api.booking.domain.ResourceInactiveException;
import com.reservations.api.booking.domain.SlotUnavailableException;
import com.reservations.api.booking.service.BookingHistoryService;
import com.reservations.api.booking.service.BookingService;
import com.reservations.api.resource.domain.ResourceNotFoundException;
import com.reservations.api.shared.config.TimeConfig;
import com.reservations.api.shared.error.SuggestedSlot;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(BookingController.class)
@Import(TimeConfig.class)
class BookingControllerTest {

    private static final UUID RESOURCE_ID = UUID.fromString("0b0c5c1e-8f0a-4d6e-9a77-1b2c3d4e5f60");
    private static final UUID BOOKING_ID = UUID.fromString("5d7f3a9b-2c4e-4f6a-8b1d-9e0f2a4c6b8d");
    private static final UUID OCCUPANT_BOOKING_ID =
            UUID.fromString("aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee");
    private static final Instant START_AT = Instant.parse("2026-12-21T13:00:00Z");
    private static final Instant END_AT = Instant.parse("2026-12-21T14:00:00Z");
    private static final Instant NEW_START_AT = Instant.parse("2026-12-21T15:00:00Z");
    private static final Instant NEW_END_AT = Instant.parse("2026-12-21T16:00:00Z");
    private static final Instant EXPIRES_AT = Instant.parse("2026-12-19T12:05:00Z");
    private static final Instant EXPIRED_AT = Instant.parse("2026-12-19T12:06:00Z");
    private static final Instant CREATED_AT = Instant.parse("2026-12-19T12:00:00Z");
    private static final Instant CONFIRMED_AT = Instant.parse("2026-12-19T12:02:00Z");
    private static final Instant CANCELLED_AT = Instant.parse("2026-12-20T10:00:00Z");
    private static final Instant REPROGRAMMED_AT = Instant.parse("2026-12-20T11:00:00Z");
    private static final Instant PREVIOUS_START_AT = Instant.parse("2026-12-21T12:00:00Z");
    private static final Instant PREVIOUS_END_AT = Instant.parse("2026-12-21T13:00:00Z");
    private static final LocalDate FROM = LocalDate.parse("2026-12-21");
    private static final LocalDate TO = LocalDate.parse("2026-12-22");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BookingService bookingService;

    @MockitoBean
    private BookingHistoryService bookingHistoryService;

    @Test
    void availabilityReturns200WithExactShapeAndNoOccupantData() throws Exception {
        AvailabilityResponse response = availabilityResponse();
        when(bookingService.availability(RESOURCE_ID, FROM, TO)).thenReturn(response);

        mockMvc.perform(get("/api/v1/resources/{resourceId}/availability", RESOURCE_ID)
                        .param("from", "2026-12-21")
                        .param("to", "2026-12-22"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", aMapWithSize(4)))
                .andExpect(jsonPath("$.resourceId").value(RESOURCE_ID.toString()))
                .andExpect(jsonPath("$.from").value("2026-12-21"))
                .andExpect(jsonPath("$.to").value("2026-12-22"))
                .andExpect(jsonPath("$.slots", hasSize(2)))
                .andExpect(jsonPath("$.slots[0]", aMapWithSize(3)))
                .andExpect(jsonPath("$.slots[0].startAt").value("2026-12-21T12:00:00Z"))
                .andExpect(jsonPath("$.slots[0].endAt").value("2026-12-21T13:00:00Z"))
                .andExpect(jsonPath("$.slots[0].available").value(true))
                .andExpect(jsonPath("$.slots[1]", aMapWithSize(3)))
                .andExpect(jsonPath("$.slots[1].startAt").value("2026-12-21T13:00:00Z"))
                .andExpect(jsonPath("$.slots[1].endAt").value("2026-12-21T14:00:00Z"))
                .andExpect(jsonPath("$.slots[1].available").value(false))
                .andExpect(jsonPath("$.slots[0].bookingId").doesNotExist())
                .andExpect(jsonPath("$.slots[0].clientName").doesNotExist())
                .andExpect(jsonPath("$.slots[0].email").doesNotExist())
                .andExpect(jsonPath("$.slots[0].status").doesNotExist())
                .andExpect(content().string(not(containsString("clientName"))))
                .andExpect(content().string(not(containsString("@example.com"))));

        verify(bookingService).availability(RESOURCE_ID, FROM, TO);
    }

    @Test
    void availabilityWithMissingFromReturns400InvalidParameter() throws Exception {
        mockMvc.perform(get("/api/v1/resources/{resourceId}/availability", RESOURCE_ID)
                        .param("to", "2026-12-22"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.message").value("El parámetro 'from' es obligatorio."))
                .andExpect(jsonPath("$.path")
                        .value("/api/v1/resources/" + RESOURCE_ID + "/availability"))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("from")))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());

        verifyNoInteractions(bookingService);
    }

    @Test
    void availabilityWithInvalidToReturns400InvalidParameter() throws Exception {
        mockMvc.perform(get("/api/v1/resources/{resourceId}/availability", RESOURCE_ID)
                        .param("from", "2026-12-21")
                        .param("to", "no-es-fecha"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.message").value("El parámetro 'to' no es válido."))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("to")))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());

        verifyNoInteractions(bookingService);
    }

    @Test
    void availabilityWithInvalidDateRangeReturns400WithBothFields() throws Exception {
        when(bookingService.availability(RESOURCE_ID, FROM, TO))
                .thenThrow(new InvalidDateRangeException());

        mockMvc.perform(get("/api/v1/resources/{resourceId}/availability", RESOURCE_ID)
                        .param("from", "2026-12-21")
                        .param("to", "2026-12-22"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"))
                .andExpect(jsonPath("$.message").value("El rango de fechas no es válido."))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("from", "to")))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void availabilityWithUnknownResourceReturns404() throws Exception {
        when(bookingService.availability(RESOURCE_ID, FROM, TO))
                .thenThrow(new ResourceNotFoundException(RESOURCE_ID));

        mockMvc.perform(get("/api/v1/resources/{resourceId}/availability", RESOURCE_ID)
                        .param("from", "2026-12-21")
                        .param("to", "2026-12-22"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.message")
                        .value("No se encontró el recurso con id '" + RESOURCE_ID + "'."))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void availabilityWithInactiveResourceReturns409WithoutSuggestionOrErrors() throws Exception {
        when(bookingService.availability(RESOURCE_ID, FROM, TO))
                .thenThrow(new ResourceInactiveException());

        mockMvc.perform(get("/api/v1/resources/{resourceId}/availability", RESOURCE_ID)
                        .param("from", "2026-12-21")
                        .param("to", "2026-12-22"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$", aMapWithSize(5)))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("RESOURCE_INACTIVE"))
                .andExpect(jsonPath("$.message").value("El recurso no está disponible para reservas."))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void createValidBookingReturns201WithLocationAndExactBookingShape() throws Exception {
        BookingResponse response = bookingResponse();
        when(bookingService.create(any(CreateBookingRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validCreateBody()))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/v1/bookings/" + BOOKING_ID)))
                .andExpect(jsonPath("$", aMapWithSize(16)))
                .andExpect(jsonPath("$.id").value(BOOKING_ID.toString()))
                .andExpect(jsonPath("$.startAt").value("2026-12-21T13:00:00Z"))
                .andExpect(jsonPath("$.endAt").value("2026-12-21T14:00:00Z"))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.clientName").value("Ana Pérez"))
                .andExpect(jsonPath("$.email").value("Ana@Example.COM"))
                .andExpect(jsonPath("$.phone").value("+5491112345678"))
                .andExpect(jsonPath("$.note").value("Primera visita"))
                .andExpect(jsonPath("$.expiresAt").value("2026-12-19T12:05:00Z"))
                .andExpect(jsonPath("$.expiredAt").value("2026-12-19T12:06:00Z"))
                .andExpect(jsonPath("$.createdAt").value("2026-12-19T12:00:00Z"))
                .andExpect(jsonPath("$.confirmedAt").value("2026-12-19T12:02:00Z"))
                .andExpect(jsonPath("$.cancelledAt").value("2026-12-20T10:00:00Z"))
                .andExpect(jsonPath("$.reprogrammedAt").value("2026-12-20T11:00:00Z"))
                .andExpect(jsonPath("$.previousStartAt").value("2026-12-21T12:00:00Z"))
                .andExpect(jsonPath("$.previousEndAt").value("2026-12-21T13:00:00Z"))
                .andExpect(jsonPath("$.updatedAt").doesNotExist())
                .andExpect(jsonPath("$.resourceId").doesNotExist());

        ArgumentCaptor<CreateBookingRequest> captor =
                ArgumentCaptor.forClass(CreateBookingRequest.class);
        verify(bookingService).create(captor.capture());
        CreateBookingRequest request = captor.getValue();
        assertThat(request.resourceId()).isEqualTo(RESOURCE_ID);
        assertThat(request.startAt()).isEqualTo(START_AT);
        assertThat(request.clientName()).isEqualTo("Ana Pérez");
        assertThat(request.email()).isEqualTo("Ana@Example.COM");
        assertThat(request.phone()).isEqualTo("+5491112345678");
        assertThat(request.note()).isEqualTo("Primera visita");
    }

    @Test
    void createInvalidRequestReturns400WithFieldViolations() throws Exception {
        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidCreateBody()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.path").value("/api/v1/bookings"))
                .andExpect(jsonPath("$.errors[*].field", hasItems(
                        "resourceId", "startAt", "clientName", "email", "phone", "note")))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());

        verifyNoInteractions(bookingService);
    }

    @Test
    void createWithMalformedStartAtReturns400MalformedRequestWithField() throws Exception {
        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validCreateBody()
                                .replace("\"startAt\": \"2026-12-21T13:00:00Z\"",
                                        "\"startAt\": \"no-es-un-instant\"")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("startAt")))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());

        verifyNoInteractions(bookingService);
    }

    @Test
    void createWithInvalidSlotReturns400WithStartAtField() throws Exception {
        when(bookingService.create(any(CreateBookingRequest.class)))
                .thenThrow(new InvalidSlotException());

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validCreateBody()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_SLOT"))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("startAt")))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void createWithUnknownResourceReturns404() throws Exception {
        when(bookingService.create(any(CreateBookingRequest.class)))
                .thenThrow(new ResourceNotFoundException(RESOURCE_ID));

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validCreateBody()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void createWithInactiveResourceReturns409() throws Exception {
        when(bookingService.create(any(CreateBookingRequest.class)))
                .thenThrow(new ResourceInactiveException());

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validCreateBody()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("RESOURCE_INACTIVE"))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void createWithOccupiedSlotReturns409WithSuggestedSlotAndNoOccupantData() throws Exception {
        when(bookingService.create(any(CreateBookingRequest.class)))
                .thenThrow(new SlotUnavailableException(
                        new SuggestedSlot(NEW_START_AT, NEW_END_AT)));

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validCreateBody()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$", aMapWithSize(6)))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("SLOT_NOT_AVAILABLE"))
                .andExpect(jsonPath("$.message")
                        .value("El turno solicitado ya no está disponible."))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.suggestedSlot", aMapWithSize(2)))
                .andExpect(jsonPath("$.suggestedSlot.startAt").value("2026-12-21T15:00:00Z"))
                .andExpect(jsonPath("$.suggestedSlot.endAt").value("2026-12-21T16:00:00Z"))
                .andExpect(jsonPath("$.suggestedSlot.id").doesNotExist())
                .andExpect(jsonPath("$.suggestedSlot.bookingId").doesNotExist())
                .andExpect(jsonPath("$.suggestedSlot.clientName").doesNotExist())
                .andExpect(jsonPath("$.suggestedSlot.email").doesNotExist())
                .andExpect(content().string(not(containsString("ocupante@example.com"))))
                .andExpect(content().string(not(containsString(OCCUPANT_BOOKING_ID.toString()))));
    }

    @Test
    void createWithPendingLimitExceededReturns409WithoutSuggestion() throws Exception {
        when(bookingService.create(any(CreateBookingRequest.class)))
                .thenThrow(new PendingBookingLimitExceededException());

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validCreateBody()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$", aMapWithSize(5)))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("PENDING_BOOKING_LIMIT_EXCEEDED"))
                .andExpect(jsonPath("$.message")
                        .value("Ya existe un bloqueo temporal vigente para este email."))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void confirmValidRequestReturns200AndDelegatesTrimmedEmailAndId() throws Exception {
        when(bookingService.confirm(BOOKING_ID, "ana@example.com"))
                .thenReturn(bookingResponse());

        mockMvc.perform(post("/api/v1/bookings/{bookingId}/confirm", BOOKING_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"  ana@example.com  \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(BOOKING_ID.toString()))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        verify(bookingService).confirm(BOOKING_ID, "ana@example.com");
    }

    @Test
    void confirmInvalidRequestReturns400WithEmailField() throws Exception {
        mockMvc.perform(post("/api/v1/bookings/{bookingId}/confirm", BOOKING_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"no-es-un-email\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("email")))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());

        verifyNoInteractions(bookingService);
    }

    @Test
    void confirmWithEmailMismatchReturns400WithEmailField() throws Exception {
        when(bookingService.confirm(BOOKING_ID, "otro@example.com"))
                .thenThrow(new BookingEmailMismatchException());

        mockMvc.perform(post("/api/v1/bookings/{bookingId}/confirm", BOOKING_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"otro@example.com\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("EMAIL_MISMATCH"))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("email")))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void confirmWithUnknownBookingReturns404BookingNotFound() throws Exception {
        when(bookingService.confirm(BOOKING_ID, "ana@example.com"))
                .thenThrow(new BookingNotFoundException(BOOKING_ID));

        mockMvc.perform(post("/api/v1/bookings/{bookingId}/confirm", BOOKING_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"ana@example.com\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("BOOKING_NOT_FOUND"))
                .andExpect(jsonPath("$.message")
                        .value("No se encontró la reserva con id '" + BOOKING_ID + "'."))
                .andExpect(jsonPath("$.path")
                        .value("/api/v1/bookings/" + BOOKING_ID + "/confirm"));
    }

    @Test
    void confirmWithInactiveResourceReturns409() throws Exception {
        when(bookingService.confirm(BOOKING_ID, "ana@example.com"))
                .thenThrow(new ResourceInactiveException());

        mockMvc.perform(post("/api/v1/bookings/{bookingId}/confirm", BOOKING_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"ana@example.com\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESOURCE_INACTIVE"))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void confirmWithExpiredBookingReturns409() throws Exception {
        when(bookingService.confirm(BOOKING_ID, "ana@example.com"))
                .thenThrow(new BookingExpiredException());

        mockMvc.perform(post("/api/v1/bookings/{bookingId}/confirm", BOOKING_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"ana@example.com\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOOKING_EXPIRED"))
                .andExpect(jsonPath("$.message").value("El bloqueo temporal ha expirado."));
    }

    @Test
    void confirmWithInvalidBookingStateReturns409() throws Exception {
        when(bookingService.confirm(BOOKING_ID, "ana@example.com"))
                .thenThrow(new InvalidBookingStateException());

        mockMvc.perform(post("/api/v1/bookings/{bookingId}/confirm", BOOKING_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"ana@example.com\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_BOOKING_STATE"));
    }

    @Test
    void cancelValidRequestReturns200AndDelegatesTrimmedEmailAndId() throws Exception {
        BookingResponse response = bookingResponse(
                BookingStatus.CANCELLED, null, null);
        when(bookingService.cancel(BOOKING_ID, "ana@example.com")).thenReturn(response);

        mockMvc.perform(post("/api/v1/bookings/{bookingId}/cancel", BOOKING_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"  ana@example.com  \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(BOOKING_ID.toString()))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.phone").value(nullValue()))
                .andExpect(jsonPath("$.note").value(nullValue()));

        verify(bookingService).cancel(BOOKING_ID, "ana@example.com");
    }

    @Test
    void cancelInvalidRequestReturns400WithEmailField() throws Exception {
        mockMvc.perform(post("/api/v1/bookings/{bookingId}/cancel", BOOKING_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"no-es-un-email\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("email")));

        verifyNoInteractions(bookingService);
    }

    @Test
    void cancelWithEmailMismatchReturns400WithEmailField() throws Exception {
        when(bookingService.cancel(BOOKING_ID, "otro@example.com"))
                .thenThrow(new BookingEmailMismatchException());

        mockMvc.perform(post("/api/v1/bookings/{bookingId}/cancel", BOOKING_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"otro@example.com\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EMAIL_MISMATCH"))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("email")));
    }

    @Test
    void cancelWithAlreadyStartedBookingReturns409() throws Exception {
        when(bookingService.cancel(BOOKING_ID, "ana@example.com"))
                .thenThrow(new BookingAlreadyStartedException());

        mockMvc.perform(post("/api/v1/bookings/{bookingId}/cancel", BOOKING_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"ana@example.com\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("BOOKING_ALREADY_STARTED"))
                .andExpect(jsonPath("$.message").value("El turno ya ha comenzado."))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void cancelWithUnknownBookingReturns404() throws Exception {
        when(bookingService.cancel(BOOKING_ID, "ana@example.com"))
                .thenThrow(new BookingNotFoundException(BOOKING_ID));

        mockMvc.perform(post("/api/v1/bookings/{bookingId}/cancel", BOOKING_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"ana@example.com\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("BOOKING_NOT_FOUND"));
    }

    @Test
    void rescheduleValidRequestReturns200AndDelegatesStartAtAndTrimmedEmail() throws Exception {
        when(bookingService.reschedule(BOOKING_ID, NEW_START_AT, "ana@example.com"))
                .thenReturn(bookingResponse());

        mockMvc.perform(post("/api/v1/bookings/{bookingId}/reschedule", BOOKING_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "startAt": "2026-12-21T15:00:00Z",
                                  "email": "  ana@example.com  "
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(BOOKING_ID.toString()))
                .andExpect(jsonPath("$.startAt").value("2026-12-21T13:00:00Z"));

        verify(bookingService).reschedule(BOOKING_ID, NEW_START_AT, "ana@example.com");
    }

    @Test
    void rescheduleInvalidRequestReturns400WithStartAtAndEmailFields() throws Exception {
        mockMvc.perform(post("/api/v1/bookings/{bookingId}/reschedule", BOOKING_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "startAt": null,
                                  "email": "no-es-un-email"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[*].field",
                        containsInAnyOrder("startAt", "email")))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());

        verifyNoInteractions(bookingService);
    }

    @Test
    void rescheduleWithMalformedStartAtReturns400MalformedRequestWithField() throws Exception {
        mockMvc.perform(post("/api/v1/bookings/{bookingId}/reschedule", BOOKING_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "startAt": "no-es-un-instant",
                                  "email": "ana@example.com"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("startAt")));

        verifyNoInteractions(bookingService);
    }

    @Test
    void rescheduleWithEmailMismatchReturns400WithEmailField() throws Exception {
        when(bookingService.reschedule(BOOKING_ID, NEW_START_AT, "otro@example.com"))
                .thenThrow(new BookingEmailMismatchException());

        mockMvc.perform(post("/api/v1/bookings/{bookingId}/reschedule", BOOKING_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validRescheduleBody("otro@example.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EMAIL_MISMATCH"))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("email")));
    }

    @Test
    void rescheduleWithInvalidSlotReturns400WithStartAtField() throws Exception {
        when(bookingService.reschedule(BOOKING_ID, NEW_START_AT, "ana@example.com"))
                .thenThrow(new InvalidSlotException());

        mockMvc.perform(post("/api/v1/bookings/{bookingId}/reschedule", BOOKING_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validRescheduleBody("ana@example.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SLOT"))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("startAt")))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void rescheduleWithUnknownBookingReturns404() throws Exception {
        when(bookingService.reschedule(BOOKING_ID, NEW_START_AT, "ana@example.com"))
                .thenThrow(new BookingNotFoundException(BOOKING_ID));

        mockMvc.perform(post("/api/v1/bookings/{bookingId}/reschedule", BOOKING_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validRescheduleBody("ana@example.com")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("BOOKING_NOT_FOUND"));
    }

    @Test
    void rescheduleWithInactiveResourceReturns409() throws Exception {
        when(bookingService.reschedule(BOOKING_ID, NEW_START_AT, "ana@example.com"))
                .thenThrow(new ResourceInactiveException());

        mockMvc.perform(post("/api/v1/bookings/{bookingId}/reschedule", BOOKING_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validRescheduleBody("ana@example.com")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESOURCE_INACTIVE"))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void rescheduleWithInvalidBookingStateReturns409() throws Exception {
        when(bookingService.reschedule(BOOKING_ID, NEW_START_AT, "ana@example.com"))
                .thenThrow(new InvalidBookingStateException());

        mockMvc.perform(post("/api/v1/bookings/{bookingId}/reschedule", BOOKING_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validRescheduleBody("ana@example.com")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_BOOKING_STATE"));
    }

    @Test
    void rescheduleWithAlreadyStartedBookingReturns409() throws Exception {
        when(bookingService.reschedule(BOOKING_ID, NEW_START_AT, "ana@example.com"))
                .thenThrow(new BookingAlreadyStartedException());

        mockMvc.perform(post("/api/v1/bookings/{bookingId}/reschedule", BOOKING_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validRescheduleBody("ana@example.com")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOOKING_ALREADY_STARTED"))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void rescheduleWithOccupiedSlotReturns409WithSuggestedSlotAndNoOccupantData() throws Exception {
        when(bookingService.reschedule(BOOKING_ID, NEW_START_AT, "ana@example.com"))
                .thenThrow(new SlotUnavailableException(
                        new SuggestedSlot(NEW_START_AT, NEW_END_AT)));

        mockMvc.perform(post("/api/v1/bookings/{bookingId}/reschedule", BOOKING_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validRescheduleBody("ana@example.com")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$", aMapWithSize(6)))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("SLOT_NOT_AVAILABLE"))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.suggestedSlot", aMapWithSize(2)))
                .andExpect(jsonPath("$.suggestedSlot.startAt").value("2026-12-21T15:00:00Z"))
                .andExpect(jsonPath("$.suggestedSlot.endAt").value("2026-12-21T16:00:00Z"))
                .andExpect(jsonPath("$.suggestedSlot.email").doesNotExist())
                .andExpect(jsonPath("$.suggestedSlot.id").doesNotExist())
                .andExpect(content().string(not(containsString("ocupante@example.com"))))
                .andExpect(content().string(not(containsString(OCCUPANT_BOOKING_ID.toString()))));
    }

    @Test
    void rescheduleWithSlotConstraintFallbackReturns409WithoutSuggestedSlot() throws Exception {
        when(bookingService.reschedule(BOOKING_ID, NEW_START_AT, "ana@example.com"))
                .thenThrow(new SlotUnavailableException());

        mockMvc.perform(post("/api/v1/bookings/{bookingId}/reschedule", BOOKING_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validRescheduleBody("ana@example.com")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$", aMapWithSize(5)))
                .andExpect(jsonPath("$.code").value("SLOT_NOT_AVAILABLE"))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void listBookingsReturns200WithExactListShape() throws Exception {
        when(bookingService.listByResource(RESOURCE_ID, FROM, TO))
                .thenReturn(List.of(bookingResponse()));

        mockMvc.perform(get("/api/v1/resources/{resourceId}/bookings", RESOURCE_ID)
                        .param("from", "2026-12-21")
                        .param("to", "2026-12-22"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0]", aMapWithSize(16)))
                .andExpect(jsonPath("$[0].id").value(BOOKING_ID.toString()))
                .andExpect(jsonPath("$[0].startAt").value("2026-12-21T13:00:00Z"))
                .andExpect(jsonPath("$[0].endAt").value("2026-12-21T14:00:00Z"))
                .andExpect(jsonPath("$[0].status").value("CONFIRMED"))
                .andExpect(jsonPath("$[0].clientName").value("Ana Pérez"))
                .andExpect(jsonPath("$[0].email").value("Ana@Example.COM"))
                .andExpect(jsonPath("$[0].phone").value("+5491112345678"))
                .andExpect(jsonPath("$[0].note").value("Primera visita"))
                .andExpect(jsonPath("$[0].expiresAt").value("2026-12-19T12:05:00Z"))
                .andExpect(jsonPath("$[0].expiredAt").value("2026-12-19T12:06:00Z"))
                .andExpect(jsonPath("$[0].createdAt").value("2026-12-19T12:00:00Z"))
                .andExpect(jsonPath("$[0].confirmedAt").value("2026-12-19T12:02:00Z"))
                .andExpect(jsonPath("$[0].cancelledAt").value("2026-12-20T10:00:00Z"))
                .andExpect(jsonPath("$[0].reprogrammedAt").value("2026-12-20T11:00:00Z"))
                .andExpect(jsonPath("$[0].previousStartAt").value("2026-12-21T12:00:00Z"))
                .andExpect(jsonPath("$[0].previousEndAt").value("2026-12-21T13:00:00Z"))
                .andExpect(jsonPath("$[0].updatedAt").doesNotExist())
                .andExpect(jsonPath("$[0].resourceId").doesNotExist());

        verify(bookingService).listByResource(RESOURCE_ID, FROM, TO);
    }

    @Test
    void listBookingsWithMissingToReturns400InvalidParameter() throws Exception {
        mockMvc.perform(get("/api/v1/resources/{resourceId}/bookings", RESOURCE_ID)
                        .param("from", "2026-12-21"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.message").value("El parámetro 'to' es obligatorio."))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("to")))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());

        verifyNoInteractions(bookingService);
    }

    @Test
    void listBookingsWithInvalidFromReturns400InvalidParameter() throws Exception {
        mockMvc.perform(get("/api/v1/resources/{resourceId}/bookings", RESOURCE_ID)
                        .param("from", "no-es-fecha")
                        .param("to", "2026-12-22"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.message").value("El parámetro 'from' no es válido."))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("from")));

        verifyNoInteractions(bookingService);
    }

    @Test
    void listBookingsWithInvalidDateRangeReturns400() throws Exception {
        when(bookingService.listByResource(RESOURCE_ID, FROM, TO))
                .thenThrow(new InvalidDateRangeException());

        mockMvc.perform(get("/api/v1/resources/{resourceId}/bookings", RESOURCE_ID)
                        .param("from", "2026-12-21")
                        .param("to", "2026-12-22"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("from", "to")));
    }

    @Test
    void listBookingsWithUnknownResourceReturns404() throws Exception {
        when(bookingService.listByResource(RESOURCE_ID, FROM, TO))
                .thenThrow(new ResourceNotFoundException(RESOURCE_ID));

        mockMvc.perform(get("/api/v1/resources/{resourceId}/bookings", RESOURCE_ID)
                        .param("from", "2026-12-21")
                        .param("to", "2026-12-22"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void getBookingReturns200WithExactBookingShape() throws Exception {
        when(bookingHistoryService.getBooking(BOOKING_ID)).thenReturn(bookingResponse());

        mockMvc.perform(get("/api/v1/bookings/{bookingId}", BOOKING_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", aMapWithSize(16)))
                .andExpect(jsonPath("$.id").value(BOOKING_ID.toString()))
                .andExpect(jsonPath("$.startAt").value("2026-12-21T13:00:00Z"))
                .andExpect(jsonPath("$.endAt").value("2026-12-21T14:00:00Z"))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.clientName").value("Ana Pérez"))
                .andExpect(jsonPath("$.email").value("Ana@Example.COM"))
                .andExpect(jsonPath("$.phone").value("+5491112345678"))
                .andExpect(jsonPath("$.note").value("Primera visita"))
                .andExpect(jsonPath("$.expiresAt").value("2026-12-19T12:05:00Z"))
                .andExpect(jsonPath("$.expiredAt").value("2026-12-19T12:06:00Z"))
                .andExpect(jsonPath("$.createdAt").value("2026-12-19T12:00:00Z"))
                .andExpect(jsonPath("$.confirmedAt").value("2026-12-19T12:02:00Z"))
                .andExpect(jsonPath("$.cancelledAt").value("2026-12-20T10:00:00Z"))
                .andExpect(jsonPath("$.reprogrammedAt").value("2026-12-20T11:00:00Z"))
                .andExpect(jsonPath("$.previousStartAt").value("2026-12-21T12:00:00Z"))
                .andExpect(jsonPath("$.previousEndAt").value("2026-12-21T13:00:00Z"))
                .andExpect(jsonPath("$.updatedAt").doesNotExist())
                .andExpect(jsonPath("$.resourceId").doesNotExist());

        verify(bookingHistoryService).getBooking(BOOKING_ID);
        verifyNoInteractions(bookingService);
    }

    @Test
    void getBookingHistoryReturns200WithExactEventShapeAndNoPersonalData() throws Exception {
        List<BookingEventResponse> history = List.of(
                new BookingEventResponse(
                        BookingEventType.CREATED,
                        CREATED_AT,
                        null,
                        BookingStatus.PENDING,
                        START_AT,
                        END_AT,
                        null,
                        null),
                new BookingEventResponse(
                        BookingEventType.CONFIRMED,
                        CONFIRMED_AT,
                        BookingStatus.PENDING,
                        BookingStatus.CONFIRMED,
                        START_AT,
                        END_AT,
                        null,
                        null),
                new BookingEventResponse(
                        BookingEventType.RESCHEDULED,
                        REPROGRAMMED_AT,
                        BookingStatus.CONFIRMED,
                        BookingStatus.CONFIRMED,
                        START_AT,
                        END_AT,
                        PREVIOUS_START_AT,
                        PREVIOUS_END_AT));
        when(bookingHistoryService.getHistory(BOOKING_ID)).thenReturn(history);

        mockMvc.perform(get("/api/v1/bookings/{bookingId}/history", BOOKING_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0]", aMapWithSize(8)))
                .andExpect(jsonPath("$[0].eventType").value("CREATED"))
                .andExpect(jsonPath("$[0].occurredAt").value("2026-12-19T12:00:00Z"))
                .andExpect(jsonPath("$[0].fromStatus").value(nullValue()))
                .andExpect(jsonPath("$[0].toStatus").value("PENDING"))
                .andExpect(jsonPath("$[0].startAt").value("2026-12-21T13:00:00Z"))
                .andExpect(jsonPath("$[0].endAt").value("2026-12-21T14:00:00Z"))
                .andExpect(jsonPath("$[0].previousStartAt").value(nullValue()))
                .andExpect(jsonPath("$[0].previousEndAt").value(nullValue()))
                .andExpect(jsonPath("$[1].eventType").value("CONFIRMED"))
                .andExpect(jsonPath("$[1].fromStatus").value("PENDING"))
                .andExpect(jsonPath("$[1].toStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$[2].eventType").value("RESCHEDULED"))
                .andExpect(jsonPath("$[2].fromStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$[2].toStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$[2].previousStartAt").value("2026-12-21T12:00:00Z"))
                .andExpect(jsonPath("$[2].previousEndAt").value("2026-12-21T13:00:00Z"))
                .andExpect(jsonPath("$[0].bookingId").doesNotExist())
                .andExpect(jsonPath("$[0].resourceId").doesNotExist())
                .andExpect(jsonPath("$[0].clientName").doesNotExist())
                .andExpect(jsonPath("$[0].email").doesNotExist())
                .andExpect(jsonPath("$[0].phone").doesNotExist())
                .andExpect(jsonPath("$[0].note").doesNotExist())
                .andExpect(content().string(not(containsString("clientName"))))
                .andExpect(content().string(not(containsString("@example.com"))))
                .andExpect(content().string(not(containsString("Ana Pérez"))))
                .andExpect(content().string(not(containsString("+5491112345678"))))
                .andExpect(content().string(not(containsString("Primera visita"))));

        verify(bookingHistoryService).getHistory(BOOKING_ID);
        verifyNoInteractions(bookingService);
    }

    @Test
    void getBookingHistoryReturns200WithEmptyArrayWhenThereAreNoEvents() throws Exception {
        when(bookingHistoryService.getHistory(BOOKING_ID)).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/bookings/{bookingId}/history", BOOKING_ID))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));

        verify(bookingHistoryService).getHistory(BOOKING_ID);
        verifyNoInteractions(bookingService);
    }

    @Test
    void getBookingWithUnknownBookingReturns404BookingNotFoundUniform() throws Exception {
        when(bookingHistoryService.getBooking(BOOKING_ID))
                .thenThrow(new BookingNotFoundException(BOOKING_ID));

        mockMvc.perform(get("/api/v1/bookings/{bookingId}", BOOKING_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("BOOKING_NOT_FOUND"))
                .andExpect(jsonPath("$.message")
                        .value("No se encontró la reserva con id '" + BOOKING_ID + "'."))
                .andExpect(jsonPath("$.path").value("/api/v1/bookings/" + BOOKING_ID))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());

        verify(bookingHistoryService).getBooking(BOOKING_ID);
        verifyNoInteractions(bookingService);
    }

    @Test
    void getBookingHistoryWithUnknownBookingReturns404BookingNotFoundUniform() throws Exception {
        when(bookingHistoryService.getHistory(BOOKING_ID))
                .thenThrow(new BookingNotFoundException(BOOKING_ID));

        mockMvc.perform(get("/api/v1/bookings/{bookingId}/history", BOOKING_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("BOOKING_NOT_FOUND"))
                .andExpect(jsonPath("$.message")
                        .value("No se encontró la reserva con id '" + BOOKING_ID + "'."))
                .andExpect(jsonPath("$.path")
                        .value("/api/v1/bookings/" + BOOKING_ID + "/history"))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());

        verify(bookingHistoryService).getHistory(BOOKING_ID);
        verifyNoInteractions(bookingService);
    }

    @Test
    void malformedUuidPathReturns400InvalidParameterWithField() throws Exception {
        mockMvc.perform(get("/api/v1/resources/not-a-uuid/availability")
                        .param("from", "2026-12-21")
                        .param("to", "2026-12-22"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("resourceId")));

        mockMvc.perform(post("/api/v1/bookings/not-a-uuid/confirm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"ana@example.com\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("bookingId")));

        mockMvc.perform(get("/api/v1/bookings/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("bookingId")));

        mockMvc.perform(get("/api/v1/bookings/not-a-uuid/history"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("bookingId")));

        verifyNoInteractions(bookingService, bookingHistoryService);
    }

    @Test
    void unexpectedServiceExceptionReturns500UniformWithoutInternalDetails() throws Exception {
        when(bookingService.availability(RESOURCE_ID, FROM, TO))
                .thenThrow(new IllegalStateException("secret internal detail"));

        mockMvc.perform(get("/api/v1/resources/{resourceId}/availability", RESOURCE_ID)
                        .param("from", "2026-12-21")
                        .param("to", "2026-12-22"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.message").value("Ocurrió un error interno."))
                .andExpect(content().string(not(containsString("secret internal detail"))));
    }

    private static AvailabilityResponse availabilityResponse() {
        return new AvailabilityResponse(
                RESOURCE_ID,
                FROM,
                TO,
                List.of(
                        new SlotAvailabilityResponse(
                                Instant.parse("2026-12-21T12:00:00Z"),
                                Instant.parse("2026-12-21T13:00:00Z"),
                                true),
                        new SlotAvailabilityResponse(
                                START_AT,
                                END_AT,
                                false)));
    }

    private static BookingResponse bookingResponse() {
        return bookingResponse(BookingStatus.CONFIRMED, "+5491112345678", "Primera visita");
    }

    private static BookingResponse bookingResponse(
            BookingStatus status, String phone, String note) {
        return new BookingResponse(
                BOOKING_ID,
                START_AT,
                END_AT,
                status,
                "Ana Pérez",
                "Ana@Example.COM",
                phone,
                note,
                EXPIRES_AT,
                EXPIRED_AT,
                CREATED_AT,
                CONFIRMED_AT,
                CANCELLED_AT,
                REPROGRAMMED_AT,
                PREVIOUS_START_AT,
                PREVIOUS_END_AT);
    }

    private static String validCreateBody() {
        return """
                {
                  "resourceId": "%s",
                  "startAt": "2026-12-21T13:00:00Z",
                  "clientName": "  Ana Pérez  ",
                  "email": "  Ana@Example.COM  ",
                  "phone": "  +5491112345678  ",
                  "note": "  Primera visita  "
                }
                """.formatted(RESOURCE_ID);
    }

    private static String invalidCreateBody() {
        return """
                {
                  "resourceId": null,
                  "startAt": null,
                  "clientName": "   ",
                  "email": "no-es-un-email",
                  "phone": "%s",
                  "note": "%s"
                }
                """.formatted("1".repeat(31), "n".repeat(501));
    }

    private static String validRescheduleBody(String email) {
        return """
                {
                  "startAt": "2026-12-21T15:00:00Z",
                  "email": "%s"
                }
                """.formatted(email);
    }
}
