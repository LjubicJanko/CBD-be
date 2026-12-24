package cbd.order_tracker.service.impl;

import cbd.order_tracker.model.DeadlineStatus;
import cbd.order_tracker.model.NotificationType;
import cbd.order_tracker.model.Tenant;
import cbd.order_tracker.model.enums.Feature;
import cbd.order_tracker.repository.OrderRepository;
import cbd.order_tracker.repository.OrderRepository.DeadlineCandidate;
import cbd.order_tracker.repository.TenantRepository;
import cbd.order_tracker.service.DeadlineAlertService;
import cbd.order_tracker.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DeadlineAlertServiceImpl implements DeadlineAlertService {

	private static final Logger log = LoggerFactory.getLogger(DeadlineAlertServiceImpl.class);

	private final TenantRepository tenantRepository;
	private final OrderRepository orderRepository;
	private final NotificationService notificationService;

	@Override
	public int sendDueAlerts(LocalDate today) {
		return tenantRepository.findAll().stream()
				.filter(Tenant::isActive)
				.filter(tenant -> tenant.getFeatures().contains(Feature.ORDERS.getKey()))
				.mapToInt(tenant -> alertTenant(tenant.getId(), today))
				.sum();
	}

	private int alertTenant(Long tenantId, LocalDate today) {
		List<DeadlineCandidate> candidates;
		try {
			candidates = orderRepository.findDeadlineCandidates(DeadlineStatus.lastAtRiskDate(today), tenantId);
		} catch (Exception e) {
			log.error("Deadline alerts failed for tenant {}", tenantId, e);
			return 0;
		}
		int alerted = 0;
		for (DeadlineCandidate candidate : candidates) {
			LocalDate dueDate = candidate.getPlannedEndingDate();
			NotificationType type = dueDate.isBefore(today) ? NotificationType.ORDER_LATE : NotificationType.ORDER_AT_RISK;
			try {
				if (notificationService.alertDeadline(candidate.getId(), dueDate, type)) {
					alerted++;
				}
			} catch (Exception e) {
				log.error("Deadline alert failed for order {}", candidate.getId(), e);
			}
		}
		return alerted;
	}
}
