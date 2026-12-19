package com.reservations.api.resource.api.dto;

import com.reservations.api.resource.domain.ResourceType;

import java.util.UUID;

public record ResourceSummaryResponse(
        UUID id,
        String name,
        ResourceType type,
        int capacity,
        boolean active) {
}
