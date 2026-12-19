package com.reservations.api.resource.api.dto;

import com.reservations.api.resource.domain.Resource;
import com.reservations.api.resource.domain.ScheduleWindow;

import java.util.List;

public final class ResourceMapper {

    private ResourceMapper() {
    }

    public static ResourceResponse toResponse(Resource resource) {
        List<ScheduleWindowResponse> schedule = resource.getSchedule().stream()
                .map(ResourceMapper::toScheduleWindowResponse)
                .toList();
        return new ResourceResponse(
                resource.getId(),
                resource.getName(),
                resource.getType(),
                resource.getCapacity(),
                resource.getLocation(),
                resource.getDescription(),
                resource.getTimezone(),
                resource.getSlotDurationMinutes(),
                resource.getBufferMinutes(),
                resource.isActive(),
                schedule,
                resource.getCreatedAt(),
                resource.getUpdatedAt(),
                resource.getDeactivatedAt(),
                resource.getActivatedAt());
    }

    public static ResourceSummaryResponse toSummaryResponse(Resource resource) {
        return new ResourceSummaryResponse(
                resource.getId(),
                resource.getName(),
                resource.getType(),
                resource.getCapacity(),
                resource.isActive());
    }

    public static ScheduleWindowResponse toScheduleWindowResponse(ScheduleWindow window) {
        return new ScheduleWindowResponse(
                window.getDayOfWeek(),
                window.getOpeningTime(),
                window.getClosingTime());
    }

    public static List<ScheduleWindow> toScheduleWindows(List<ScheduleWindowRequest> requests) {
        return requests.stream()
                .map(ResourceMapper::toScheduleWindow)
                .toList();
    }

    public static ScheduleWindow toScheduleWindow(ScheduleWindowRequest request) {
        return new ScheduleWindow(
                request.dayOfWeek(),
                request.openingTime(),
                request.closingTime());
    }
}
