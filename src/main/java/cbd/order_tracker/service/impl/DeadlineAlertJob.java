package cbd.order_tracker.service.impl;

import cbd.order_tracker.model.DeadlineStatus;
import cbd.order_tracker.service.DeadlineAlertService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DeadlineAlertJob {

	private static final Logger log = LoggerFactory.getLogger(DeadlineAlertJob.class);

	private final DeadlineAlertService deadlineAlertService;

	@Scheduled(cron = "0 0 7 * * *", zone = DeadlineStatus.ZONE_ID)
	public void run() {
		try {
			int alerted = deadlineAlertService.sendDueAlerts(DeadlineStatus.today());
			log.info("Deadline alert job complete: {} orders alerted", alerted);
		} catch (Exception e) {
			log.error("Deadline alert job failed", e);
		}
	}
}
