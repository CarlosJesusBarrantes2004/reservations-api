package com.reservations.api.resource.api.dto;

import com.reservations.api.resource.domain.ResourceType;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ResourceResponse(
        UUID id,
        String name,
        ResourceType type,
        int capacity,
        String location,
        String description,
        String timezone,
        int slotDurationMinutes,
        int bufferMinutes,
        boolean active,
        List<ScheduleWindowResponse> schedule,
        Instant createdAt,
        Instant updatedAt,
        Instant deactivatedAt,
        Instant activatedAt) {
}
