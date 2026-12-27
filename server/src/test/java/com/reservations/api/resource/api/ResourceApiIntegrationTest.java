package com.reservations.api.resource.api;

import com.jayway.jsonpath.JsonPath;
import com.reservations.api.booking.repository.BookingRepository;
import com.reservations.api.resource.repository.ResourceRepository;
import com.reservations.api.support.TestDatabaseCleaner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ResourceApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ResourceRepository resourceRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanDatabase() {
        new TestDatabaseCleaner(jdbcTemplate).deleteBookingsAndEvents();
        resourceRepository.deleteAll();
    }

    @Test
    void resourceLifecycleThroughHttpApi() throws Exception {
        MvcResult createResult = mockMvc.perform(post("/api/v1/resources")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody()))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.name").value("Cancha 1"))
                .andExpect(jsonPath("$.type").value("COURT"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.createdAt").value(endsWith("Z")))
                .andReturn();

        String resourceId = JsonPath.read(
                createResult.getResponse().getContentAsString(), "$.id");
        assertThat(createResult.getResponse().getHeader("Location"))
                .endsWith("/api/v1/resources/" + resourceId);

        mockMvc.perform(get("/api/v1/resources/{id}", resourceId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(resourceId))
                .andExpect(jsonPath("$.name").value("Cancha 1"))
                .andExpect(jsonPath("$.timezone").value("America/Argentina/Buenos_Aires"))
                .andExpect(jsonPath("$.slotDurationMinutes").value(60))
                .andExpect(jsonPath("$.bufferMinutes").value(10))
                .andExpect(jsonPath("$.schedule[0].dayOfWeek").value("MONDAY"))
                .andExpect(jsonPath("$.schedule[0].openingTime").value("09:00"))
                .andExpect(jsonPath("$.active").value(true));

        mockMvc.perform(get("/api/v1/resources"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(resourceId))
                .andExpect(jsonPath("$[0].active").value(true));

        mockMvc.perform(post("/api/v1/resources/{id}/deactivate", resourceId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.deactivatedAt").value(endsWith("Z")));

        mockMvc.perform(get("/api/v1/resources"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get("/api/v1/resources").param("includeInactive", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(resourceId))
                .andExpect(jsonPath("$[0].active").value(false));

        mockMvc.perform(post("/api/v1/resources/{id}/activate", resourceId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.activatedAt").value(endsWith("Z")));

        mockMvc.perform(get("/api/v1/resources"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(resourceId))
                .andExpect(jsonPath("$[0].active").value(true));
    }

    private static String createBody() {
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
                    { "dayOfWeek": "MONDAY", "openingTime": "09:00", "closingTime": "18:00" },
                    { "dayOfWeek": "WEDNESDAY", "openingTime": "10:00", "closingTime": "16:00" }
                  ]
                }
                """;
    }
}
