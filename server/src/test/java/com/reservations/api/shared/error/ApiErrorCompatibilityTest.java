package com.reservations.api.shared.error;

import com.reservations.api.booking.domain.BookingAlreadyStartedException;
import com.reservations.api.booking.domain.BookingEmailMismatchException;
import com.reservations.api.booking.domain.BookingExpiredException;
import com.reservations.api.booking.domain.BookingNotFoundException;
import com.reservations.api.booking.domain.InvalidBookingStateException;
import com.reservations.api.booking.domain.InvalidDateRangeException;
import com.reservations.api.booking.domain.InvalidSlotException;
import com.reservations.api.booking.domain.PendingBookingLimitExceededException;
import com.reservations.api.booking.domain.ResourceInactiveException;
import com.reservations.api.booking.domain.SlotUnavailableException;
import com.reservations.api.resource.domain.DuplicateResourceNameException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ApiErrorCompatibilityTest {

    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");
    private static final UUID BOOKING_ID = UUID.fromString("5b3f8a0e-4f33-4a6e-9f5b-8f7c1a2b3c4d");
    private static final Instant SUGGESTED_START = Instant.parse("2026-12-23T14:00:00Z");
    private static final Instant SUGGESTED_END = Instant.parse("2026-12-23T15:00:00Z");

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new ProbeController())
            .setControllerAdvice(new GlobalExceptionHandler(Clock.fixed(NOW, ZoneOffset.UTC)))
            .build();

    @Test
    void existingResourceErrorKeepsUniformFormatWithoutNewFields() throws Exception {
        mockMvc.perform(get("/probe/duplicate-resource"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.timestamp").value("2026-12-22T10:00:00Z"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE_NAME"))
                .andExpect(jsonPath("$.message").value("Ya existe un recurso con el nombre 'Cancha 1'."))
                .andExpect(jsonPath("$.path").value("/probe/duplicate-resource"))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist())
                .andExpect(content().string(not(containsString("suggestedSlot"))));
    }

    @Test
    void slotUnavailableIncludesSuggestedSlotWhenPresent() throws Exception {
        mockMvc.perform(get("/probe/slot-unavailable-suggested"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("SLOT_NOT_AVAILABLE"))
                .andExpect(jsonPath("$.message").value("El turno solicitado ya no está disponible."))
                .andExpect(jsonPath("$.path").value("/probe/slot-unavailable-suggested"))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.suggestedSlot.startAt").value("2026-12-23T14:00:00Z"))
                .andExpect(jsonPath("$.suggestedSlot.endAt").value("2026-12-23T15:00:00Z"))
                .andExpect(content().string(not(containsString(BOOKING_ID.toString()))))
                .andExpect(content().string(not(containsString("occupant"))));
    }

    @Test
    void slotUnavailableWithoutSuggestionOmitsSuggestedSlot() throws Exception {
        mockMvc.perform(get("/probe/slot-unavailable"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("SLOT_NOT_AVAILABLE"))
                .andExpect(jsonPath("$.message").value("El turno solicitado ya no está disponible."))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void bookingEmailMismatchPropagatesEmailFieldViolation() throws Exception {
        mockMvc.perform(get("/probe/email-mismatch"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("EMAIL_MISMATCH"))
                .andExpect(jsonPath("$.message").value("El email no coincide con el registrado en la reserva."))
                .andExpect(jsonPath("$.errors[0].field").value("email"))
                .andExpect(jsonPath("$.errors[0].message").isNotEmpty())
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void invalidSlotPropagatesStartAtFieldViolation() throws Exception {
        mockMvc.perform(get("/probe/invalid-slot"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_SLOT"))
                .andExpect(jsonPath("$.message").value("El turno solicitado no es válido o no está disponible para reservar."))
                .andExpect(jsonPath("$.errors[0].field").value("startAt"))
                .andExpect(jsonPath("$.errors[0].message").isNotEmpty())
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void invalidDateRangePropagatesFromAndToFieldViolations() throws Exception {
        mockMvc.perform(get("/probe/invalid-date-range"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"))
                .andExpect(jsonPath("$.message").value("El rango de fechas no es válido."))
                .andExpect(jsonPath("$.errors[*].field", hasItems("from", "to")))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void bookingNotFoundReturns404UniformError() throws Exception {
        mockMvc.perform(get("/probe/booking-not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("BOOKING_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("No se encontró la reserva con id '" + BOOKING_ID + "'."))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void inactiveResourceReturns409WithoutSuggestion() throws Exception {
        mockMvc.perform(get("/probe/resource-inactive"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("RESOURCE_INACTIVE"))
                .andExpect(jsonPath("$.message").value("El recurso no está disponible para reservas."))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void pendingBookingLimitReturns409WithoutSuggestion() throws Exception {
        mockMvc.perform(get("/probe/pending-limit"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("PENDING_BOOKING_LIMIT_EXCEEDED"))
                .andExpect(jsonPath("$.message").value("Ya existe un bloqueo temporal vigente para este email."))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void bookingExpiredReturns409UniformError() throws Exception {
        mockMvc.perform(get("/probe/booking-expired"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("BOOKING_EXPIRED"))
                .andExpect(jsonPath("$.message").value("El bloqueo temporal ha expirado."))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void bookingAlreadyStartedReturns409UniformError() throws Exception {
        mockMvc.perform(get("/probe/booking-started"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("BOOKING_ALREADY_STARTED"))
                .andExpect(jsonPath("$.message").value("El turno ya ha comenzado."))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void invalidBookingStateReturns409UniformError() throws Exception {
        mockMvc.perform(get("/probe/invalid-state"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("INVALID_BOOKING_STATE"))
                .andExpect(jsonPath("$.message").value("La reserva no permite esta operación en su estado actual."))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void missingRequiredQueryParameterReturns400InvalidParameter() throws Exception {
        mockMvc.perform(get("/probe/missing-param"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.message").value(containsString("from")))
                .andExpect(jsonPath("$.errors[0].field").value("from"))
                .andExpect(jsonPath("$.errors[0].message").isNotEmpty())
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void apiErrorSixArgumentConstructorRemainsCompatible() {
        ApiError error = new ApiError(NOW, 400, ErrorCode.VALIDATION_ERROR, "mensaje", "/path", null);

        assertThat(error.errors()).isEmpty();
        assertThat(error.suggestedSlot()).isNull();
        ApiError withSuggestion = new ApiError(
                NOW, 409, ErrorCode.SLOT_NOT_AVAILABLE, "mensaje", "/path",
                List.of(new FieldViolation("startAt", "detalle")),
                new SuggestedSlot(SUGGESTED_START, SUGGESTED_END));
        assertThat(withSuggestion.suggestedSlot().startAt()).isEqualTo(SUGGESTED_START);
    }

    @RestController
    static class ProbeController {

        @GetMapping("/probe/duplicate-resource")
        void duplicateResource() {
            throw new DuplicateResourceNameException("Cancha 1");
        }

        @GetMapping("/probe/booking-not-found")
        void bookingNotFound() {
            throw new BookingNotFoundException(BOOKING_ID);
        }

        @GetMapping("/probe/email-mismatch")
        void emailMismatch() {
            throw new BookingEmailMismatchException();
        }

        @GetMapping("/probe/invalid-slot")
        void invalidSlot() {
            throw new InvalidSlotException();
        }

        @GetMapping("/probe/invalid-date-range")
        void invalidDateRange() {
            throw new InvalidDateRangeException();
        }

        @GetMapping("/probe/resource-inactive")
        void resourceInactive() {
            throw new ResourceInactiveException();
        }

        @GetMapping("/probe/slot-unavailable")
        void slotUnavailable() {
            throw new SlotUnavailableException();
        }

        @GetMapping("/probe/slot-unavailable-suggested")
        void slotUnavailableSuggested() {
            throw new SlotUnavailableException(new SuggestedSlot(SUGGESTED_START, SUGGESTED_END));
        }

        @GetMapping("/probe/pending-limit")
        void pendingLimit() {
            throw new PendingBookingLimitExceededException();
        }

        @GetMapping("/probe/booking-expired")
        void bookingExpired() {
            throw new BookingExpiredException();
        }

        @GetMapping("/probe/booking-started")
        void bookingStarted() {
            throw new BookingAlreadyStartedException();
        }

        @GetMapping("/probe/invalid-state")
        void invalidState() {
            throw new InvalidBookingStateException();
        }

        @GetMapping("/probe/missing-param")
        String missingParam(@RequestParam("from") String from) {
            return from;
        }
    }
}
