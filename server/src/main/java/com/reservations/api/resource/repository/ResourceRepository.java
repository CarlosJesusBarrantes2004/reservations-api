package com.reservations.api.resource.repository;

import com.reservations.api.resource.domain.Resource;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ResourceRepository extends JpaRepository<Resource, UUID> {

    Optional<Resource> findByNameNormalized(String nameNormalized);

    boolean existsByNameNormalized(String nameNormalized);

    List<Resource> findAllByActiveTrueOrderByNameNormalizedAsc();

    List<Resource> findAllByOrderByNameNormalizedAsc();

    /**
     * Acquires a pessimistic write lock on the resource row until the surrounding transaction ends.
     * Every booking creation must acquire this same lock before inserting a booking so that
     * deactivation and booking creation serialize (see spec 001, §5.2).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Resource r where r.id = :id")
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "5000"))
    Optional<Resource> findByIdForUpdate(@Param("id") UUID id);
}
