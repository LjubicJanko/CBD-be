package cbd.order_tracker.model;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

public enum DeadlineStatus {
	LATE,
	AT_RISK;

	public static final String ZONE_ID = "Europe/Belgrade";
	private static final int AT_RISK_DAYS = 3;

	public static LocalDate today() {
		return today(Clock.systemUTC());
	}

	public static LocalDate today(Clock clock) {
		return LocalDate.now(clock.withZone(ZoneId.of(ZONE_ID)));
	}

	public static LocalDate lastAtRiskDate(LocalDate today) {
		return today.plusDays(AT_RISK_DAYS);
	}

	public static DeadlineStatus of(LocalDate plannedEndingDate, OrderStatus status,
			OrderExecutionStatus executionStatus, LocalDate today) {
		boolean eligible = plannedEndingDate != null
				&& executionStatus == OrderExecutionStatus.ACTIVE
				&& status != null
				&& status != OrderStatus.SHIPPED
				&& status != OrderStatus.DONE;
		if (!eligible || plannedEndingDate.isAfter(lastAtRiskDate(today))) {
			return null;
		}
		return plannedEndingDate.isBefore(today) ? LATE : AT_RISK;
	}
}
