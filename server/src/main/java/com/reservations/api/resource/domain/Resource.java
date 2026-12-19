package com.reservations.api.resource.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import org.hibernate.annotations.Check;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(
        name = "resources",
        uniqueConstraints = @UniqueConstraint(
                name = "ux_resources_name_normalized",
                columnNames = "name_normalized"),
        indexes = @Index(
                name = "ix_resources_active_name",
                columnList = "active, name_normalized"))
@Check(name = "ck_resources_type", constraints = "type IN ('COURT', 'CONSULTING_ROOM', 'BARBER', 'WORKSHOP', 'OTHER')")
@Check(name = "ck_resources_capacity", constraints = "capacity >= 1")
@Check(name = "ck_resources_slot_duration", constraints = "slot_duration_minutes > 0")
@Check(name = "ck_resources_buffer", constraints = "buffer_minutes >= 0")
public class Resource {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "name_normalized", nullable = false, length = 100)
    private String nameNormalized;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20)
    private ResourceType type;

    @Column(name = "capacity", nullable = false)
    private int capacity;

    @Column(name = "location", length = 150)
    private String location;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "timezone", nullable = false, length = 64)
    private String timezone;

    @Column(name = "slot_duration_minutes", nullable = false)
    private int slotDurationMinutes;

    @Column(name = "buffer_minutes", nullable = false)
    private int bufferMinutes;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deactivated_at")
    private Instant deactivatedAt;

    @Column(name = "activated_at")
    private Instant activatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @ElementCollection
    @CollectionTable(
            name = "resource_schedules",
            joinColumns = @JoinColumn(name = "resource_id"),
            uniqueConstraints = @UniqueConstraint(
                    name = "ux_resource_schedules_resource_day",
                    columnNames = {"resource_id", "day_of_week"}))
    @Check(name = "ck_resource_schedules_closing_after_opening", constraints = "closing_time > opening_time")
    private List<ScheduleWindow> schedule = new ArrayList<>();

    protected Resource() {
    }

    public Resource(
            String name,
            String nameNormalized,
            ResourceType type,
            int capacity,
            String location,
            String description,
            String timezone,
            int slotDurationMinutes,
            int bufferMinutes,
            List<ScheduleWindow> schedule,
            Instant now) {
        this.id = UUID.randomUUID();
        this.name = Objects.requireNonNull(name, "name must not be null");
        this.nameNormalized = Objects.requireNonNull(nameNormalized, "nameNormalized must not be null");
        this.type = Objects.requireNonNull(type, "type must not be null");
        this.capacity = capacity;
        this.location = location;
        this.description = description;
        this.timezone = Objects.requireNonNull(timezone, "timezone must not be null");
        this.slotDurationMinutes = slotDurationMinutes;
        this.bufferMinutes = bufferMinutes;
        this.schedule = new ArrayList<>(Objects.requireNonNull(schedule, "schedule must not be null"));
        this.active = true;
        this.createdAt = Objects.requireNonNull(now, "now must not be null");
        this.updatedAt = now;
    }

    public void deactivate(Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        if (!active) {
            return;
        }
        this.active = false;
        this.deactivatedAt = now;
        this.updatedAt = now;
    }

    public void activate(Instant now) {
        Objects.requireNonNull(now, "now must not be null");
        if (active) {
            return;
        }
        this.active = true;
        this.activatedAt = now;
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getNameNormalized() {
        return nameNormalized;
    }

    public ResourceType getType() {
        return type;
    }

    public int getCapacity() {
        return capacity;
    }

    public String getLocation() {
        return location;
    }

    public String getDescription() {
        return description;
    }

    public String getTimezone() {
        return timezone;
    }

    public int getSlotDurationMinutes() {
        return slotDurationMinutes;
    }

    public int getBufferMinutes() {
        return bufferMinutes;
    }

    public boolean isActive() {
        return active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getDeactivatedAt() {
        return deactivatedAt;
    }

    public Instant getActivatedAt() {
        return activatedAt;
    }

    public long getVersion() {
        return version;
    }

    public List<ScheduleWindow> getSchedule() {
        return List.copyOf(schedule);
    }
}
