package com.reservations.api.resource.api;

import com.reservations.api.resource.api.dto.CreateResourceRequest;
import com.reservations.api.resource.api.dto.ResourceResponse;
import com.reservations.api.resource.api.dto.ResourceSummaryResponse;
import com.reservations.api.resource.api.dto.ScheduleWindowResponse;
import com.reservations.api.resource.domain.DuplicateResourceNameException;
import com.reservations.api.resource.domain.ResourceHasFutureBookingsException;
import com.reservations.api.resource.domain.ResourceNotFoundException;
import com.reservations.api.resource.domain.ResourceType;
import com.reservations.api.resource.service.ResourceService;
import com.reservations.api.shared.config.TimeConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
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

@WebMvcTest(ResourceController.class)
@Import(TimeConfig.class)
class ResourceControllerTest {

    private static final UUID RESOURCE_ID = UUID.fromString("0b0c5c1e-8f0a-4d6e-9a77-1b2c3d4e5f60");
    private static final Instant CREATED_AT = Instant.parse("2026-12-18T15:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ResourceService resourceService;

    @Test
    void createValidResourceReturns201WithLocationAndBody() throws Exception {
        when(resourceService.create(any(CreateResourceRequest.class))).thenReturn(response(true));

        mockMvc.perform(post("/api/v1/resources")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validCreateBody()))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/v1/resources/" + RESOURCE_ID)))
                .andExpect(jsonPath("$.id").value(RESOURCE_ID.toString()))
                .andExpect(jsonPath("$.name").value("Cancha 1"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.schedule[0].dayOfWeek").value("MONDAY"))
                .andExpect(jsonPath("$.schedule[0].openingTime").value("09:00"))
                .andExpect(jsonPath("$.createdAt").value("2026-12-18T15:00:00Z"));

        verify(resourceService).create(any(CreateResourceRequest.class));
    }

    @Test
    void createInvalidResourceReturns400WithFieldViolations() throws Exception {
        mockMvc.perform(post("/api/v1/resources")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidCreateBody()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.path").value("/api/v1/resources"))
                .andExpect(jsonPath("$.errors[*].field", hasItems("name", "capacity")));

        verifyNoInteractions(resourceService);
    }

    @Test
    void createWithUnknownTypeReturns400MalformedRequest() throws Exception {
        mockMvc.perform(post("/api/v1/resources")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validCreateBody().replace("\"COURT\"", "\"PISCINA\"")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"))
                .andExpect(jsonPath("$.errors[*].field", hasItem("type")));

        verifyNoInteractions(resourceService);
    }

    @Test
    void createDuplicateNameReturns409WithUniformErrorFormat() throws Exception {
        when(resourceService.create(any(CreateResourceRequest.class)))
                .thenThrow(new DuplicateResourceNameException("Cancha 1"));

        mockMvc.perform(post("/api/v1/resources")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validCreateBody()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE_NAME"))
                .andExpect(jsonPath("$.message").value("Ya existe un recurso con el nombre 'Cancha 1'."))
                .andExpect(jsonPath("$.path").value("/api/v1/resources"))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(content().string(not(containsString("ResourceResponse"))))
                .andExpect(content().string(not(containsString("resource.domain"))));
    }

    @Test
    void listByDefaultReturnsOnlyActiveResources() throws Exception {
        when(resourceService.list(false)).thenReturn(List.of(summary(true)));

        mockMvc.perform(get("/api/v1/resources"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(RESOURCE_ID.toString()))
                .andExpect(jsonPath("$[0].name").value("Cancha 1"))
                .andExpect(jsonPath("$[0].type").value("COURT"))
                .andExpect(jsonPath("$[0].capacity").value(10))
                .andExpect(jsonPath("$[0].active").value(true));

        verify(resourceService).list(false);
    }

    @Test
    void listWithIncludeInactiveReturnsInactiveResourcesToo() throws Exception {
        ResourceSummaryResponse inactive = new ResourceSummaryResponse(
                UUID.fromString("11111111-1111-1111-1111-111111111111"),
                "Cancha 2", ResourceType.WORKSHOP, 5, false);
        when(resourceService.list(true)).thenReturn(List.of(summary(true), inactive));

        mockMvc.perform(get("/api/v1/resources").param("includeInactive", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[1].active").value(false));

        verify(resourceService).list(true);
    }

    @Test
    void listWithNonBooleanIncludeInactiveReturns400InvalidParameter() throws Exception {
        mockMvc.perform(get("/api/v1/resources").param("includeInactive", "maybe"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));

        verifyNoInteractions(resourceService);
    }

    @Test
    void getExistingInactiveResourceReturns200() throws Exception {
        when(resourceService.get(RESOURCE_ID)).thenReturn(response(false));

        mockMvc.perform(get("/api/v1/resources/{id}", RESOURCE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(RESOURCE_ID.toString()))
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.deactivatedAt").exists());
    }

    @Test
    void getMissingResourceReturns404ResourceNotFound() throws Exception {
        when(resourceService.get(RESOURCE_ID)).thenThrow(new ResourceNotFoundException(RESOURCE_ID));

        mockMvc.perform(get("/api/v1/resources/{id}", RESOURCE_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.path").value("/api/v1/resources/" + RESOURCE_ID));
    }

    @Test
    void getWithMalformedUuidReturns400InvalidParameter() throws Exception {
        mockMvc.perform(get("/api/v1/resources/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.errors[*].field", hasItem("id")));

        verifyNoInteractions(resourceService);
    }

    @Test
    void deactivateWithFutureBookingsReturns409Conflict() throws Exception {
        when(resourceService.deactivate(RESOURCE_ID))
                .thenThrow(new ResourceHasFutureBookingsException(RESOURCE_ID));

        mockMvc.perform(post("/api/v1/resources/{id}/deactivate", RESOURCE_ID))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("RESOURCE_HAS_FUTURE_BOOKINGS"));
    }

    @Test
    void deactivateAlreadyInactiveResourceReturns200Idempotent() throws Exception {
        when(resourceService.deactivate(RESOURCE_ID)).thenReturn(response(false));

        mockMvc.perform(post("/api/v1/resources/{id}/deactivate", RESOURCE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void deactivateWithLockTimeoutReturns409ResourceBusy() throws Exception {
        when(resourceService.deactivate(RESOURCE_ID))
                .thenThrow(new CannotAcquireLockException("lock timeout"));

        mockMvc.perform(post("/api/v1/resources/{id}/deactivate", RESOURCE_ID))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("RESOURCE_BUSY"));
    }

    @Test
    void activateResourceReturns200() throws Exception {
        when(resourceService.activate(RESOURCE_ID)).thenReturn(response(true));

        mockMvc.perform(post("/api/v1/resources/{id}/activate", RESOURCE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void unexpectedErrorReturns500WithoutInternalDetails() throws Exception {
        when(resourceService.list(false)).thenThrow(new IllegalStateException("secret internal detail"));

        mockMvc.perform(get("/api/v1/resources"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.message").value("Ocurrió un error interno."))
                .andExpect(content().string(not(containsString("secret internal detail"))));
    }

    private static String validCreateBody() {
        return """
                {
                  "name": "Cancha 1",
                  "type": "COURT",
                  "capacity": 10,
                  "location": "Sede Norte",
                  "description": "Cancha de fútbol 5",
                  "timezone": "America/Argentina/Buenos_Aires",
                  "slotDurationMinutes": 60,
                  "bufferMinutes": 10,
                  "schedule": [
                    { "dayOfWeek": "MONDAY", "openingTime": "09:00", "closingTime": "18:00" }
                  ]
                }
                """;
    }

    private static String invalidCreateBody() {
        return """
                {
                  "name": "   ",
                  "type": "COURT",
                  "capacity": 0,
                  "timezone": "America/Argentina/Buenos_Aires",
                  "slotDurationMinutes": 60,
                  "bufferMinutes": 10,
                  "schedule": [
                    { "dayOfWeek": "MONDAY", "openingTime": "09:00", "closingTime": "18:00" }
                  ]
                }
                """;
    }

    private static ResourceResponse response(boolean active) {
        return new ResourceResponse(
                RESOURCE_ID,
                "Cancha 1",
                ResourceType.COURT,
                10,
                "Sede Norte",
                "Cancha de fútbol 5",
                "America/Argentina/Buenos_Aires",
                60,
                10,
                active,
                List.of(new ScheduleWindowResponse(
                        DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(18, 0))),
                CREATED_AT,
                CREATED_AT,
                active ? null : CREATED_AT.plusSeconds(60),
                null);
    }

    private static ResourceSummaryResponse summary(boolean active) {
        return new ResourceSummaryResponse(RESOURCE_ID, "Cancha 1", ResourceType.COURT, 10, active);
    }
}
