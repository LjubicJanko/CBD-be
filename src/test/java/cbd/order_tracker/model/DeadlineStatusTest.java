package cbd.order_tracker.model;

import cbd.order_tracker.StoppedClock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class DeadlineStatusTest {

	private static final LocalDate TODAY = LocalDate.parse("2026-12-24");

	@ParameterizedTest
	@CsvSource(nullValues = "null", value = {
			"2026-12-23, LATE",
			"2026-12-24, AT_RISK",
			"2026-12-27, AT_RISK",
			"2026-12-28, null"
	})
	void dateBoundaries(LocalDate date, DeadlineStatus expected) {
		assertThat(DeadlineStatus.of(date, OrderStatus.DESIGN, OrderExecutionStatus.ACTIVE, TODAY)).isEqualTo(expected);
	}

	@ParameterizedTest
	@CsvSource(nullValues = "null", value = {
			"null, DESIGN, ACTIVE",
			"2026-12-23, DESIGN, PAUSED",
			"2026-12-23, DESIGN, CANCELED",
			"2026-12-23, DESIGN, ARCHIVED",
			"2026-12-23, SHIPPED, ACTIVE",
			"2026-12-23, DONE, ACTIVE",
			"2026-12-23, null, ACTIVE",
			"2026-12-23, DESIGN, null"
	})
	void ineligibleOrdersHaveNoStatus(LocalDate date, OrderStatus status, OrderExecutionStatus execution) {
		assertThat(DeadlineStatus.of(date, status, execution, TODAY)).isNull();
	}

	@ParameterizedTest
	@CsvSource({
			"2026-12-23T22:59:59Z, 2026-12-23",
			"2026-12-23T23:00:00Z, 2026-12-24",
			"2026-07-23T21:59:59Z, 2026-07-23",
			"2026-07-23T22:00:00Z, 2026-07-24"
	})
	void todayChangesAtMidnightInBelgrade(Instant now, LocalDate expected) {
		assertThat(DeadlineStatus.today(Clock.fixed(now, ZoneOffset.UTC))).isEqualTo(expected);
	}

	@Test
	void theCurrentDateIsTheBelgradeDateNotTheUtcDate() {
		try (var ignored = StoppedClock.at("2000-12-31T23:30:00Z")) {
			assertThat(DeadlineStatus.today()).isEqualTo(LocalDate.parse("2001-01-01"));
		}
	}

	@Test
	void theRiskWindowEndsThreeDaysAfterToday() {
		assertThat(DeadlineStatus.lastAtRiskDate(TODAY)).isEqualTo(LocalDate.parse("2026-12-27"));
	}
}
