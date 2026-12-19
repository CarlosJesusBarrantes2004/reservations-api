package com.reservations.api.resource.api.dto;

import com.reservations.api.resource.domain.ResourceType;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class CreateResourceRequestValidationTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void acceptsValidRequest() {
        assertThat(violations(validRequest())).isEmpty();
    }

    @Test
    void acceptsRequestWithoutOptionalLocationAndDescription() {
        CreateResourceRequest request = request(
                "Cancha 1", ResourceType.COURT, 10, null, null,
                "America/Argentina/Buenos_Aires", 60, 10, defaultSchedule());

        assertThat(violations(request)).isEmpty();
    }

    @Test
    void stripsOuterWhitespaceFromNameInConstructor() {
        CreateResourceRequest request = request(
                "  Cancha 1  ", ResourceType.COURT, 10, null, null,
                "America/Argentina/Buenos_Aires", 60, 10, defaultSchedule());

        assertThat(request.name()).isEqualTo("Cancha 1");
    }

    @Test
    void rejectsBlankName() {
        assertThat(violations(request(
                "", ResourceType.COURT, 10, null, null,
                "America/Argentina/Buenos_Aires", 60, 10, defaultSchedule())))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("name"));
        assertThat(violations(request(
                "   ", ResourceType.COURT, 10, null, null,
                "America/Argentina/Buenos_Aires", 60, 10, defaultSchedule())))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("name"));
    }

    @Test
    void acceptsNameOfMaximumLength() {
        assertThat(violations(request(
                "a".repeat(100), ResourceType.COURT, 10, null, null,
                "America/Argentina/Buenos_Aires", 60, 10, defaultSchedule())))
                .isEmpty();
    }

    @Test
    void rejectsNameLongerThanMaximumLength() {
        assertThat(violations(request(
                "a".repeat(101), ResourceType.COURT, 10, null, null,
                "America/Argentina/Buenos_Aires", 60, 10, defaultSchedule())))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("name"));
    }

    @Test
    void acceptsLocationAndDescriptionAtMaximumLength() {
        CreateResourceRequest request = request(
                "Cancha 1", ResourceType.COURT, 10, "l".repeat(150), "d".repeat(500),
                "America/Argentina/Buenos_Aires", 60, 10, defaultSchedule());

        assertThat(violations(request)).isEmpty();
    }

    @Test
    void rejectsLocationAndDescriptionLongerThanMaximumLength() {
        assertThat(violations(request(
                "Cancha 1", ResourceType.COURT, 10, "l".repeat(151), null,
                "America/Argentina/Buenos_Aires", 60, 10, defaultSchedule())))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("location"));
        assertThat(violations(request(
                "Cancha 1", ResourceType.COURT, 10, null, "d".repeat(501),
                "America/Argentina/Buenos_Aires", 60, 10, defaultSchedule())))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("description"));
    }

    @Test
    void rejectsCapacityLessThanOne() {
        assertThat(violations(request(
                "Cancha 1", ResourceType.COURT, 0, null, null,
                "America/Argentina/Buenos_Aires", 60, 10, defaultSchedule())))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("capacity"));
        assertThat(violations(request(
                "Cancha 1", ResourceType.COURT, -1, null, null,
                "America/Argentina/Buenos_Aires", 60, 10, defaultSchedule())))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("capacity"));
        assertThat(violations(request(
                "Cancha 1", ResourceType.COURT, 1, null, null,
                "America/Argentina/Buenos_Aires", 60, 10, defaultSchedule())))
                .isEmpty();
    }

    @Test
    void rejectsNullType() {
        assertThat(violations(request(
                "Cancha 1", null, 10, null, null,
                "America/Argentina/Buenos_Aires", 60, 10, defaultSchedule())))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("type"));
    }

    @Test
    void rejectsMissingRequiredFields() {
        assertThat(violations(request(
                "Cancha 1", ResourceType.COURT, null, null, null,
                "America/Argentina/Buenos_Aires", 60, 10, defaultSchedule())))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("capacity"));
        assertThat(violations(request(
                "Cancha 1", ResourceType.COURT, 10, null, null,
                "America/Argentina/Buenos_Aires", null, 10, defaultSchedule())))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("slotDurationMinutes"));
        assertThat(violations(request(
                "Cancha 1", ResourceType.COURT, 10, null, null,
                "America/Argentina/Buenos_Aires", 60, null, defaultSchedule())))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("bufferMinutes"));
    }

    @Test
    void rejectsInvalidOrEmptyTimeZone() {
        assertThat(violations(request(
                "Cancha 1", ResourceType.COURT, 10, null, null,
                "Inexistente/Zona", 60, 10, defaultSchedule())))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("timezone"));
        assertThat(violations(request(
                "Cancha 1", ResourceType.COURT, 10, null, null,
                "", 60, 10, defaultSchedule())))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("timezone"));
    }

    @Test
    void rejectsEmptySchedule() {
        assertThat(violations(request(
                "Cancha 1", ResourceType.COURT, 10, null, null,
                "America/Argentina/Buenos_Aires", 60, 10, List.of())))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("schedule"));
    }

    @Test
    void rejectsRepeatedDayInSchedule() {
        List<ScheduleWindowRequest> repeatedDays = List.of(
                new ScheduleWindowRequest(DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(12, 0)),
                new ScheduleWindowRequest(DayOfWeek.MONDAY, LocalTime.of(14, 0), LocalTime.of(18, 0)));
        CreateResourceRequest request = request(
                "Cancha 1", ResourceType.COURT, 10, null, null,
                "America/Argentina/Buenos_Aires", 60, 10, repeatedDays);

        assertThat(violations(request))
                .anyMatch(violation -> violation.getMessage().contains("repetir"));
    }

    @Test
    void acceptsScheduleWithDistinctDays() {
        List<ScheduleWindowRequest> distinctDays = List.of(
                new ScheduleWindowRequest(DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(18, 0)),
                new ScheduleWindowRequest(DayOfWeek.TUESDAY, LocalTime.of(9, 0), LocalTime.of(18, 0)));
        CreateResourceRequest request = request(
                "Cancha 1", ResourceType.COURT, 10, null, null,
                "America/Argentina/Buenos_Aires", 60, 10, distinctDays);

        assertThat(violations(request)).isEmpty();
    }

    @Test
    void rejectsClosingTimeNotAfterOpeningTime() {
        List<ScheduleWindowRequest> invalidSchedule = List.of(
                new ScheduleWindowRequest(DayOfWeek.MONDAY, LocalTime.of(18, 0), LocalTime.of(9, 0)));
        assertThat(violations(request(
                "Cancha 1", ResourceType.COURT, 10, null, null,
                "America/Argentina/Buenos_Aires", 60, 10, invalidSchedule)))
                .anyMatch(violation -> violation.getPropertyPath().toString().startsWith("schedule[0]"));

        List<ScheduleWindowRequest> equalTimes = List.of(
                new ScheduleWindowRequest(DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(9, 0)));
        assertThat(violations(request(
                "Cancha 1", ResourceType.COURT, 10, null, null,
                "America/Argentina/Buenos_Aires", 60, 10, equalTimes)))
                .anyMatch(violation -> violation.getPropertyPath().toString().startsWith("schedule[0]"));
    }

    @Test
    void rejectsSlotDurationZeroAndNegativeBuffer() {
        assertThat(violations(request(
                "Cancha 1", ResourceType.COURT, 10, null, null,
                "America/Argentina/Buenos_Aires", 0, 10, defaultSchedule())))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("slotDurationMinutes"));
        assertThat(violations(request(
                "Cancha 1", ResourceType.COURT, 10, null, null,
                "America/Argentina/Buenos_Aires", 60, -1, defaultSchedule())))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("bufferMinutes"));
    }

    private Set<ConstraintViolation<CreateResourceRequest>> violations(CreateResourceRequest request) {
        return validator.validate(request);
    }

    private static CreateResourceRequest validRequest() {
        return request(
                "Cancha 1", ResourceType.COURT, 10, "Sede Norte", "Cancha de fútbol 5",
                "America/Argentina/Buenos_Aires", 60, 10, defaultSchedule());
    }

    private static List<ScheduleWindowRequest> defaultSchedule() {
        return List.of(new ScheduleWindowRequest(
                DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(18, 0)));
    }

    private static CreateResourceRequest request(
            String name,
            ResourceType type,
            Integer capacity,
            String location,
            String description,
            String timezone,
            Integer slotDurationMinutes,
            Integer bufferMinutes,
            List<ScheduleWindowRequest> schedule) {
        return new CreateResourceRequest(
                name, type, capacity, location, description, timezone,
                slotDurationMinutes, bufferMinutes, schedule);
    }
}
