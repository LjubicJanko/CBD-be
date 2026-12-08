package cbd.order_tracker.service.impl;

import cbd.order_tracker.service.NotificationService;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Scheduled;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Order change notifications: the daily retention job. */
class NotificationPurgeJobTest {

	private final NotificationService service = mock(NotificationService.class);
	private final NotificationPurgeJob job = new NotificationPurgeJob(service);

	@Test
	void runsThePurgeDaily() throws Exception {
		Scheduled scheduled = NotificationPurgeJob.class.getMethod("run").getAnnotation(Scheduled.class);

		assertThat(scheduled.cron()).isEqualTo("0 30 3 * * *");
		assertThat(scheduled.zone()).isEqualTo("UTC");
	}

	@Test
	void runDelegatesToThePurge() {
		job.run();

		verify(service).purgeExpired();
	}

	@Test
	void aFailingPurgeDoesNotEscapeTheJob() {
		when(service.purgeExpired()).thenThrow(new IllegalStateException("db down"));

		assertThatCode(job::run).doesNotThrowAnyException();
	}
}
