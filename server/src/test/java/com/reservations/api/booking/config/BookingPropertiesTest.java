package com.reservations.api.booking.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BookingPropertiesTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(BookingConfig.class);

    @Test
    void defaultsPendingExpirationToFiveMinutes() {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(BookingProperties.class);
            assertThat(context.getBean(BookingProperties.class).pendingExpiration())
                    .isEqualTo(Duration.ofMinutes(5));
        });
    }

    @Test
    void bindsConfiguredPendingExpiration() {
        contextRunner
                .withPropertyValues("bookings.pending-expiration=PT10M")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(BookingProperties.class).pendingExpiration())
                            .isEqualTo(Duration.ofMinutes(10));
                });
    }

    @Test
    void acceptsPositiveDurationInConstructor() {
        BookingProperties properties = new BookingProperties(Duration.ofMinutes(1));

        assertThat(properties.pendingExpiration()).isEqualTo(Duration.ofMinutes(1));
    }

    @Test
    void rejectsZeroPendingExpirationInConstructor() {
        assertThatThrownBy(() -> new BookingProperties(Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsNegativePendingExpirationInConstructor() {
        assertThatThrownBy(() -> new BookingProperties(Duration.ofMinutes(-1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsNullPendingExpirationInConstructor() {
        assertThatThrownBy(() -> new BookingProperties(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void failsStartupWhenConfiguredPendingExpirationIsZero() {
        contextRunner
                .withPropertyValues("bookings.pending-expiration=PT0S")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasRootCauseInstanceOf(IllegalArgumentException.class);
                });
    }

    @Test
    void failsStartupWhenConfiguredPendingExpirationIsNegative() {
        contextRunner
                .withPropertyValues("bookings.pending-expiration=PT-1M")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasRootCauseInstanceOf(IllegalArgumentException.class);
                });
    }
}
