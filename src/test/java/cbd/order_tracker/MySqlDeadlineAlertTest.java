package cbd.order_tracker;

import cbd.order_tracker.config.TenantContext;
import cbd.order_tracker.model.DeadlineStatus;
import cbd.order_tracker.model.Notification;
import cbd.order_tracker.model.NotificationType;
import cbd.order_tracker.model.OrderRecord;
import cbd.order_tracker.model.Role;
import cbd.order_tracker.model.Tenant;
import cbd.order_tracker.model.User;
import cbd.order_tracker.model.dto.request.OrderRequestDto;
import cbd.order_tracker.model.dto.response.OrderOverviewDto;
import cbd.order_tracker.model.enums.Feature;
import cbd.order_tracker.repository.NotificationRepository;
import cbd.order_tracker.repository.OrderRepository;
import cbd.order_tracker.repository.RolesRepository;
import cbd.order_tracker.repository.TenantRepository;
import cbd.order_tracker.repository.UserRepository;
import cbd.order_tracker.service.DeadlineAlertService;
import cbd.order_tracker.service.NotificationService;
import cbd.order_tracker.service.OrderService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

@SpringBootTest(properties = {
		"spring.flyway.enabled=true",
		"spring.jpa.hibernate.ddl-auto=validate",
		"spring.jpa.show-sql=false",
		"security.jwt.secret-key=dGVzdC1vbmx5LXNlY3JldC1rZXktZm9yLWNvbnRleHQtbG9hZHMtMDAwMDAwMA=="
})
@Testcontainers(disabledWithoutDocker = true)
class MySqlDeadlineAlertTest {

	@Container
	static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0");

	private static TimeZone original;

	@DynamicPropertySource
	static void datasource(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", () -> MYSQL.getJdbcUrl() + "?serverTimezone=UTC");
		registry.add("spring.datasource.username", MYSQL::getUsername);
		registry.add("spring.datasource.password", MYSQL::getPassword);
	}

	@BeforeAll
	static void runTheJvmFarFromTheDatabaseTimeZone() {
		original = TimeZone.getDefault();
		TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Kiritimati"));
	}

	@AfterAll
	static void restoreTheTimeZone() {
		TimeZone.setDefault(original);
		SecurityContextHolder.clearContext();
		TenantContext.clear();
	}

	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private TenantRepository tenantRepository;
	@Autowired
	private RolesRepository rolesRepository;
	@Autowired
	private UserRepository userRepository;
	@Autowired
	private OrderRepository orderRepository;
	@Autowired
	private NotificationRepository notificationRepository;
	@Autowired
	private NotificationService notificationService;
	@Autowired
	private DeadlineAlertService deadlineAlertService;
	@Autowired
	private OrderService orderService;

	private OrderRecord order(Tenant tenant, LocalDate date) {
		OrderRequestDto dto = new OrderRequestDto();
		dto.setName("Jersey " + date);
		dto.setSalePrice(new BigDecimal("100"));
		dto.setAcquisitionCost(new BigDecimal("40"));
		dto.setPlannedEndingDate(date);
		OrderRecord order = new OrderRecord(dto);
		order.setTenant(tenant);
		return orderRepository.save(order);
	}

	private String stored(String column, OrderRecord order) {
		return jdbc.queryForObject("SELECT DATE_FORMAT(" + column + ", '%Y-%m-%d') FROM order_record WHERE id = ?",
				String.class, order.getId());
	}

	@Test
	void datesDoNotShiftAndParallelRunsAlertOnce() throws Exception {
		LocalDate today = DeadlineStatus.today();
		Tenant tenant = new Tenant("Acme", "acme-mysql-late");
		tenant.setFeatures(Set.of(Feature.ORDERS.getKey()));
		tenant = tenantRepository.save(tenant);
		User admin = new User("Admin", "admin-mysql-late", "pw");
		admin.setTenant(tenant);
		admin.setRoles(Set.of(rolesRepository.save(new Role("company_admin"))));
		userRepository.save(admin);
		OrderRecord late = order(tenant, today.minusDays(1));
		OrderRecord atRisk = order(tenant, today.plusDays(3));
		order(tenant, today.plusDays(4));
		TenantContext.setTenantId(tenant.getId());
		SecurityContextHolder.getContext()
				.setAuthentication(new UsernamePasswordAuthenticationToken(admin, null, List.of()));

		assertThat(stored("planned_ending_date", late)).isEqualTo(today.minusDays(1).toString());
		List<OrderOverviewDto> rows = orderService
				.fetchPageable(null, null, null, null, null, null, 0, 10, true).data;
		assertThat(rows).extracting(OrderOverviewDto::getPlannedEndingDate)
				.containsExactly(today.minusDays(1), today.plusDays(3));
		assertThat(orderService.deadlineCounts().getLate()).isEqualTo(1);
		assertThat(orderService.deadlineCounts().getAtRisk()).isEqualTo(1);

		int instances = 4;
		ExecutorService executor = Executors.newFixedThreadPool(instances);
		CyclicBarrier barrier = new CyclicBarrier(instances);
		List<CompletableFuture<Boolean>> claims = IntStream.range(0, instances)
				.mapToObj(i -> CompletableFuture.supplyAsync(() -> {
					try {
						barrier.await();
					} catch (Exception e) {
						throw new IllegalStateException(e);
					}
					return notificationService.alertDeadline(late.getId(), today.minusDays(1), NotificationType.ORDER_LATE);
				}, executor))
				.toList();
		assertThat(claims.stream().map(CompletableFuture::join).filter(claimed -> claimed)).hasSize(1);
		executor.shutdown();

		assertThat(deadlineAlertService.sendDueAlerts(today)).isEqualTo(1);
		assertThat(deadlineAlertService.sendDueAlerts(today)).isZero();

		assertThat(stored("late_alerted_for", late)).isEqualTo(today.minusDays(1).toString());
		assertThat(stored("at_risk_alerted_for", atRisk)).isEqualTo(today.plusDays(3).toString());
		assertThat(notificationRepository.findAll())
				.extracting(Notification::getOrderId, Notification::getDueDate)
				.containsExactlyInAnyOrder(
						tuple(late.getId(), today.minusDays(1)),
						tuple(atRisk.getId(), today.plusDays(3)));
	}
}
