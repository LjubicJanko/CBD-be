package cbd.order_tracker.service;

import java.time.LocalDate;

public interface DeadlineAlertService {

	int sendDueAlerts(LocalDate today);
}
