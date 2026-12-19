package com.reservations.api.resource.repository;

import com.reservations.api.resource.domain.Resource;
import com.reservations.api.resource.domain.ResourceType;
import com.reservations.api.resource.domain.ScheduleWindow;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
class ResourceRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-12-19T12:00:00Z");
    private static final ScheduleWindow DEFAULT_WINDOW = new ScheduleWindow(
            DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(18, 0));

    @Autowired
    private ResourceRepository resourceRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void findByNameNormalizedReturnsMatchingResource() {
        Resource saved = resourceRepository.saveAndFlush(resource("Cancha 1", "cancha 1"));

        assertThat(resourceRepository.findByNameNormalized("cancha 1"))
                .isPresent()
                .get()
                .extracting(Resource::getId)
                .isEqualTo(saved.getId());
        assertThat(resourceRepository.findByNameNormalized("otra")).isEmpty();
        assertThat(resourceRepository.existsByNameNormalized("cancha 1")).isTrue();
        assertThat(resourceRepository.existsByNameNormalized("otra")).isFalse();
    }

    @Test
    void findByIdForUpdateReturnsResource() {
        Resource saved = resourceRepository.saveAndFlush(resource("Cancha 1", "cancha 1"));

        assertThat(resourceRepository.findByIdForUpdate(saved.getId()))
                .isPresent()
                .get()
                .extracting(Resource::getNameNormalized)
                .isEqualTo("cancha 1");
    }

    @Test
    void rejectsDuplicateNormalizedName() {
        resourceRepository.saveAndFlush(resource("Cancha 1", "cancha 1"));

        Resource duplicate = resource("cancha 1", "cancha 1");

        assertThatThrownBy(() -> resourceRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void listingExcludesInactiveByDefaultAndIncludesItWhenRequested() {
        Resource active = resourceRepository.saveAndFlush(resource("Cancha 1", "cancha 1"));
        Resource inactive = resource("Cancha 2", "cancha 2");
        inactive.deactivate(NOW.plusSeconds(60));
        resourceRepository.saveAndFlush(inactive);

        assertThat(resourceRepository.findAllByActiveTrueOrderByNameNormalizedAsc())
                .extracting(Resource::getId)
                .containsExactly(active.getId());
        assertThat(resourceRepository.findAllByOrderByNameNormalizedAsc())
                .extracting(Resource::getId)
                .containsExactly(active.getId(), inactive.getId());
    }

    @Test
    void listingsAreOrderedByNormalizedNameAscending() {
        resourceRepository.saveAllAndFlush(List.of(
                resource("Zeta", "zeta"),
                resource("alpha", "alpha"),
                resource("Beta", "beta")));

        assertThat(resourceRepository.findAllByOrderByNameNormalizedAsc())
                .extracting(Resource::getNameNormalized)
                .containsExactly("alpha", "beta", "zeta");
        assertThat(resourceRepository.findAllByActiveTrueOrderByNameNormalizedAsc())
                .extracting(Resource::getNameNormalized)
                .containsExactly("alpha", "beta", "zeta");
    }

    @Test
    void elementCollectionPersistsOnlyOpenDays() {
        Resource resource = new Resource(
                "Cancha 1", "cancha 1", ResourceType.COURT, 10, null, null, "UTC", 60, 10,
                List.of(
                        new ScheduleWindow(DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(18, 0)),
                        new ScheduleWindow(DayOfWeek.WEDNESDAY, LocalTime.of(10, 0), LocalTime.of(16, 0))),
                NOW);
        Resource saved = resourceRepository.saveAndFlush(resource);
        entityManager.flush();
        entityManager.clear();

        Resource reloaded = resourceRepository.findById(saved.getId()).orElseThrow();
        assertThat(reloaded.getSchedule())
                .extracting(ScheduleWindow::getDayOfWeek)
                .containsExactlyInAnyOrder(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY);
    }

    @Test
    void rejectsDuplicateDayInSchedule() {
        Resource resource = new Resource(
                "Cancha 1", "cancha 1", ResourceType.COURT, 10, null, null, "UTC", 60, 10,
                List.of(
                        new ScheduleWindow(DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(12, 0)),
                        new ScheduleWindow(DayOfWeek.MONDAY, LocalTime.of(14, 0), LocalTime.of(18, 0))),
                NOW);

        assertThatThrownBy(() -> resourceRepository.saveAndFlush(resource))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsScheduleWhoseClosingTimeIsNotAfterOpeningTime() {
        Resource resource = new Resource(
                "Cancha 1", "cancha 1", ResourceType.COURT, 10, null, null, "UTC", 60, 10,
                List.of(new ScheduleWindow(DayOfWeek.MONDAY, LocalTime.of(18, 0), LocalTime.of(9, 0))),
                NOW);

        assertThatThrownBy(() -> resourceRepository.saveAndFlush(resource))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private static Resource resource(String name, String nameNormalized) {
        return new Resource(
                name, nameNormalized, ResourceType.COURT, 10, "Sede Norte", "Descripción",
                "America/Argentina/Buenos_Aires", 60, 10, List.of(DEFAULT_WINDOW), NOW);
    }
}
