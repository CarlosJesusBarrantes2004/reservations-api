package com.reservations.api.booking.repository;

import com.reservations.api.booking.domain.Booking;
import com.reservations.api.booking.domain.BookingStatus;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BookingRepository extends JpaRepository<Booking, UUID> {

    /**
     * Reads only the resource id of a booking without loading the entity into the persistence
     * context. Used before lazy expiration runs in its own transaction (see plan §3.1).
     */
    @Query("select b.resource.id from Booking b where b.id = :id")
    Optional<UUID> findResourceIdById(@Param("id") UUID id);

    /**
     * Acquires a pessimistic write lock on the booking row until the surrounding transaction ends.
     * Must be called after locking the resource row to keep the global lock order resource -> booking.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Booking b where b.id = :id")
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "5000"))
    Optional<Booking> findByIdForUpdate(@Param("id") UUID id);

    /**
     * Finds bookings of a resource whose interval {@code [startAt, endAt)} overlaps the half-open
     * range {@code [rangeStart, rangeEnd)}, restricted to the requested statuses. Ordered by
     * {@code startAt asc, id asc} for deterministic listing and availability processing.
     */
    @Query("""
            select b from Booking b
            where b.resource.id = :resourceId
              and b.status in :statuses
              and b.startAt < :rangeEnd
              and b.endAt > :rangeStart
            order by b.startAt asc, b.id asc
            """)
    List<Booking> findOverlappingByResource(
            @Param("resourceId") UUID resourceId,
            @Param("statuses") Collection<BookingStatus> statuses,
            @Param("rangeStart") Instant rangeStart,
            @Param("rangeEnd") Instant rangeEnd);

    /**
     * Checks whether any booking with one of the given statuses of the resource overlaps the
     * half-open interval {@code [startAt, endAt)}.
     */
    @Query("""
            select case when count(b) > 0 then true else false end
            from Booking b
            where b.resource.id = :resourceId
              and b.status in :statuses
              and b.startAt < :endAt
              and b.endAt > :startAt
            """)
    boolean existsOverlappingByResource(
            @Param("resourceId") UUID resourceId,
            @Param("statuses") Collection<BookingStatus> statuses,
            @Param("startAt") Instant startAt,
            @Param("endAt") Instant endAt);

    /**
     * Same overlap check as {@link #existsOverlappingByResource} but excludes the booking being
     * rescheduled so it does not collide with its own current interval.
     */
    @Query("""
            select case when count(b) > 0 then true else false end
            from Booking b
            where b.resource.id = :resourceId
              and b.status in :statuses
              and b.id <> :excludedId
              and b.startAt < :endAt
              and b.endAt > :startAt
            """)
    boolean existsOverlappingByResourceExcludingId(
            @Param("resourceId") UUID resourceId,
            @Param("statuses") Collection<BookingStatus> statuses,
            @Param("startAt") Instant startAt,
            @Param("endAt") Instant endAt,
            @Param("excludedId") UUID excludedId);

    boolean existsByEmailNormalizedAndStatus(String emailNormalized, BookingStatus status);

    /**
     * Selects PENDING bookings of the resource whose expiration has been reached ({@code <= now})
     * and locks them with PESSIMISTIC_WRITE for lazy expiration.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select b from Booking b
            where b.resource.id = :resourceId
              and b.status = com.reservations.api.booking.domain.BookingStatus.PENDING
              and b.expiresAt <= :now
            order by b.startAt asc, b.id asc
            """)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "5000"))
    List<Booking> findExpiredPendingByResourceForUpdate(
            @Param("resourceId") UUID resourceId,
            @Param("now") Instant now);

    /**
     * Selects the PENDING booking of the normalized email whose expiration has been reached
     * ({@code <= now}) and locks it with PESSIMISTIC_WRITE for lazy expiration.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select b from Booking b
            where b.emailNormalized = :emailNormalized
              and b.status = com.reservations.api.booking.domain.BookingStatus.PENDING
              and b.expiresAt <= :now
            order by b.startAt asc, b.id asc
            """)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "5000"))
    List<Booking> findExpiredPendingByEmailForUpdate(
            @Param("emailNormalized") String emailNormalized,
            @Param("now") Instant now);

    /**
     * Locking contract: every booking creation must first acquire the resource row lock via
     * {@code ResourceRepository.findByIdForUpdate(id)} in the same transaction, before inserting
     * the booking. This makes this existence check and the resource deactivation atomic with
     * respect to concurrent booking creation.
     *
     * @return true if the resource has a booking whose start is strictly after {@code now} and
     * whose status is included in {@code statuses}. A slot starting exactly at {@code now} has
     * already started and does not block deactivation.
     */
    @Query("""
            select case when count(b) > 0 then true else false end
            from Booking b
            where b.resource.id = :resourceId
              and b.status in :statuses
              and b.startAt > :now
            """)
    boolean existsBlockingFuture(
            @Param("resourceId") UUID resourceId,
            @Param("statuses") Collection<BookingStatus> statuses,
            @Param("now") Instant now);
}
