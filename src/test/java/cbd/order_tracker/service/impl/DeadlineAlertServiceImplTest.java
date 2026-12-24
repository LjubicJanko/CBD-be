package cbd.order_tracker.service.impl;

import cbd.order_tracker.model.DeadlineStatus;
import cbd.order_tracker.model.NotificationType;
import cbd.order_tracker.model.Tenant;
import cbd.order_tracker.model.enums.Feature;
import cbd.order_tracker.repository.OrderRepository;
import cbd.order_tracker.repository.OrderRepository.DeadlineCandidate;
import cbd.order_tracker.repository.TenantRepository;
import cbd.order_tracker.service.NotificationService;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DeadlineAlertServiceImplTest {

	private final TenantRepository tenantRepository = mock(TenantRepository.class);
	private final OrderRepository orderRepository = mock(OrderRepository.class);
	private final NotificationService notificationService = mock(NotificationService.class);
	private final DeadlineAlertServiceImpl service = new DeadlineAlertServiceImpl(tenantRepository, orderRepository,
			notificationService);

	private static Tenant tenant(long id) {
		Tenant tenant = new Tenant("Tenant " + id, "tenant-" + id);
		tenant.setId(id);
		tenant.setActive(true);
		tenant.setFeatures(Set.of(Feature.ORDERS.getKey()));
		return tenant;
	}

	@Test
	void aTenantWhoseOrdersCannotBeReadDoesNotStopTheTenantsAfterIt() {
		LocalDate today = LocalDate.parse("2026-03-10");
		LocalDate dueDate = today.minusDays(1);
		List<Tenant> tenants = List.of(tenant(1), tenant(2));
		DeadlineCandidate candidate = mock(DeadlineCandidate.class);
		when(candidate.getId()).thenReturn(20L);
		when(candidate.getPlannedEndingDate()).thenReturn(dueDate);
		when(tenantRepository.findAll()).thenReturn(tenants);
		when(orderRepository.findDeadlineCandidates(DeadlineStatus.lastAtRiskDate(today), 1L))
				.thenThrow(new IllegalStateException("broken tenant"));
		when(orderRepository.findDeadlineCandidates(DeadlineStatus.lastAtRiskDate(today), 2L))
				.thenReturn(List.of(candidate));
		when(notificationService.alertDeadline(20L, dueDate, NotificationType.ORDER_LATE)).thenReturn(true);

		assertThat(service.sendDueAlerts(today)).isEqualTo(1);
	}
}
