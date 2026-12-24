package cbd.order_tracker.service.impl;

import cbd.order_tracker.StoppedClock;
import cbd.order_tracker.service.DeadlineAlertService;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DeadlineAlertJobTest {

	private final DeadlineAlertService service = mock(DeadlineAlertService.class);
	private final DeadlineAlertJob job = new DeadlineAlertJob(service);

	@Test
	void runsDailyAtSevenInBelgrade() throws Exception {
		Scheduled scheduled = DeadlineAlertJob.class.getMethod("run").getAnnotation(Scheduled.class);

		assertThat(scheduled.cron()).isEqualTo("0 0 7 * * *");
		assertThat(scheduled.zone()).isEqualTo("Europe/Belgrade");
	}

	@Test
	void runSendsTheAlertsDueOnTheBelgradeDate() {
		try (var ignored = StoppedClock.at("2000-12-31T23:30:00Z")) {
			job.run();
		}

		verify(service).sendDueAlerts(LocalDate.parse("2001-01-01"));
	}

	@Test
	void aFailingRunDoesNotEscapeTheJob() {
		when(service.sendDueAlerts(any())).thenThrow(new IllegalStateException("db down"));

		assertThatCode(job::run).doesNotThrowAnyException();
	}
}
