package cbd.order_tracker.service.impl;

import cbd.order_tracker.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Deletes notifications past their retention period, in one bulk delete. */
@Component
@RequiredArgsConstructor
public class NotificationPurgeJob {

	private static final Logger log = LoggerFactory.getLogger(NotificationPurgeJob.class);

	private final NotificationService notificationService;

	// Daily at 03:30 UTC, after the attendance auto-close job.
	@Scheduled(cron = "0 30 3 * * *", zone = "UTC")
	public void run() {
		try {
			int purged = notificationService.purgeExpired();
			log.info("Notification purge job complete: {} notifications deleted", purged);
		} catch (Exception e) {
			log.error("Notification purge job failed", e);
		}
	}
}
