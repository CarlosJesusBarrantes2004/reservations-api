package com.reservations.api.support;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Test-only helper that clears booking events before bookings to respect the
 * {@code fk_booking_events_booking} foreign key. Production code has no delete operations for
 * bookings or booking events.
 */
public class TestDatabaseCleaner {

    private final JdbcTemplate jdbcTemplate;

    public TestDatabaseCleaner(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void deleteBookingEvents() {
        jdbcTemplate.update("delete from booking_events");
    }

    public void deleteBookingsAndEvents() {
        deleteBookingEvents();
        jdbcTemplate.update("delete from bookings");
    }
}
