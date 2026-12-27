package cbd.order_tracker.service.impl;

import cbd.order_tracker.config.FeatureGuard;
import cbd.order_tracker.config.TenantContext;
import cbd.order_tracker.model.DeadlineStatus;
import cbd.order_tracker.model.OrderExecutionStatus;
import cbd.order_tracker.model.OrderRecord;
import cbd.order_tracker.model.OrderStatus;
import cbd.order_tracker.model.Privilege;
import cbd.order_tracker.model.Role;
import cbd.order_tracker.model.Tenant;
import cbd.order_tracker.model.dto.request.OrderRequestDto;
import cbd.order_tracker.repository.OrderRepository;
import cbd.order_tracker.repository.OrderStatusHistoryRepository;
import cbd.order_tracker.repository.PaymentRepository;
import cbd.order_tracker.repository.TenantRepository;
import cbd.order_tracker.service.CustomOrderQueryService;
import cbd.order_tracker.service.NotificationService;
import cbd.order_tracker.util.UserUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TimeZone;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OrderServiceImplReactivationDateTest {

	private final OrderRepository orderRepository = mock(OrderRepository.class);
	private final UserUtil userUtil = mock(UserUtil.class);
	private final OrderServiceImpl service = new OrderServiceImpl(userUtil, orderRepository,
			mock(PaymentRepository.class), mock(OrderStatusHistoryRepository.class), mock(TenantRepository.class),
			mock(FeatureGuard.class), mock(NotificationService.class), mock(CustomOrderQueryService.class));
	private TimeZone original;
	private OrderRecord order;

	@BeforeEach
	void setup() {
		original = TimeZone.getDefault();
		Tenant tenant = new Tenant("Acme", "acme");
		tenant.setId(1L);
		TenantContext.setTenantId(1L);
		SecurityContextHolder.getContext().setAuthentication(
				new UsernamePasswordAuthenticationToken("tester", "pw", List.of()));
		OrderRequestDto dto = new OrderRequestDto();
		dto.setName("Jersey");
		dto.setSalePrice(BigDecimal.TEN);
		dto.setAcquisitionCost(BigDecimal.ONE);
		order = new OrderRecord(dto);
		order.setId(5L);
		order.setTenant(tenant);
		order.setStatus(OrderStatus.SEWING);
		order.setExecutionStatus(OrderExecutionStatus.PAUSED);
		when(orderRepository.findById(5L)).thenReturn(Optional.of(order));
		Role role = new Role("manufacturer");
		role.setPrivileges(Set.of(new Privilege("order-pause")));
		when(userUtil.getCurrentUserRoles()).thenReturn(Set.of(role));
	}

	@AfterEach
	void cleanup() {
		TimeZone.setDefault(original);
		TenantContext.clear();
		SecurityContextHolder.clearContext();
	}

	private static LocalDate useAServerZoneOnAnotherDateThanBelgrade() {
		ZoneId zone = Stream.of("Etc/GMT+12", "Pacific/Kiritimati")
				.map(ZoneId::of)
				.filter(z -> !LocalDate.now(z).equals(DeadlineStatus.today()))
				.findFirst().orElseThrow();
		TimeZone.setDefault(TimeZone.getTimeZone(zone));
		return LocalDate.now();
	}

	@Test
	void thePastDateCheckUsesTheBelgradeDateNotTheServerDate() {
		LocalDate serverToday = useAServerZoneOnAnotherDateThanBelgrade();
		LocalDate belgradeToday = DeadlineStatus.today();
		assertThat(serverToday).isNotEqualTo(belgradeToday);

		assertThatThrownBy(() -> service.reactivateOrder(5L, belgradeToday.minusDays(1)))
				.isInstanceOf(IllegalArgumentException.class);

		service.reactivateOrder(5L, belgradeToday);
		assertThat(order.getPlannedEndingDate()).isEqualTo(belgradeToday);
	}
}
