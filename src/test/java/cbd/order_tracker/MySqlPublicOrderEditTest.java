package cbd.order_tracker;

import cbd.order_tracker.config.TenantContext;
import cbd.order_tracker.exceptions.OrderNotEditableException;
import cbd.order_tracker.model.ContactInfo;
import cbd.order_tracker.model.OrderRecord;
import cbd.order_tracker.model.OrderStatus;
import cbd.order_tracker.model.Role;
import cbd.order_tracker.model.Tenant;
import cbd.order_tracker.model.User;
import cbd.order_tracker.model.dto.request.OrderExtensionReqDto;
import cbd.order_tracker.model.enums.Feature;
import cbd.order_tracker.repository.OrderRepository;
import cbd.order_tracker.repository.RolesRepository;
import cbd.order_tracker.repository.TenantRepository;
import cbd.order_tracker.repository.UserRepository;
import cbd.order_tracker.service.OrderService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {
		"spring.flyway.enabled=true",
		"spring.jpa.hibernate.ddl-auto=validate",
		"spring.jpa.show-sql=false",
		"security.jwt.secret-key=dGVzdC1vbmx5LXNlY3JldC1rZXktZm9yLWNvbnRleHQtbG9hZHMtMDAwMDAwMA=="
})
@Testcontainers(disabledWithoutDocker = true)
class MySqlPublicOrderEditTest {

	@Container
	static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0");

	@DynamicPropertySource
	static void datasource(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
		registry.add("spring.datasource.username", MYSQL::getUsername);
		registry.add("spring.datasource.password", MYSQL::getPassword);
	}

	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private PlatformTransactionManager transactionManager;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private TenantRepository tenantRepository;
	@Autowired
	private RolesRepository rolesRepository;
	@Autowired
	private UserRepository userRepository;
	@Autowired
	private OrderRepository orderRepository;
	@Autowired
	private OrderService orderService;

	@AfterEach
	void clearContexts() {
		TenantContext.clear();
		SecurityContextHolder.clearContext();
	}

	private static ContactInfo contact(String fullName) {
		ContactInfo contactInfo = new ContactInfo();
		contactInfo.setFullName(fullName);
		contactInfo.setPhoneNumber("+381 60 123456");
		contactInfo.setAddress("Ulica 1");
		contactInfo.setZipCode("11000");
		contactInfo.setCity("Beograd");
		return contactInfo;
	}

	private static OrderExtensionReqDto request(String name, String fullName) {
		OrderExtensionReqDto dto = new OrderExtensionReqDto();
		dto.setName(name);
		dto.setDescription("10 pieces");
		dto.setContactInfo(contact(fullName));
		return dto;
	}

	@ParameterizedTest
	@ValueSource(strings = {"full", "contact"})
	void publicEditWaitingOnAStageMoveIsRefusedAndKeepsTheNewStage(String kind) throws Exception {
		Tenant tenant = new Tenant("Acme", "acme-mysql-" + kind);
		tenant.setActive(true);
		tenant.setFeatures(Set.of(Feature.ORDER_EXTENSION.getKey()));
		tenant = tenantRepository.save(tenant);
		String slug = tenant.getSlug();
		User admin = new User("Admin", "admin-mysql-" + kind, "pw");
		admin.setTenant(tenant);
		admin.setRoles(Set.of(rolesRepository.findAll().stream()
				.filter(role -> "company_admin".equals(role.getName()))
				.findFirst()
				.orElseGet(() -> rolesRepository.save(new Role("company_admin")))));
		admin = userRepository.save(admin);
		OrderRecord order = new OrderRecord(request("jersey", "Old Name"));
		order.setTenant(tenant);
		order = orderRepository.save(order);
		Long id = order.getId();
		String trackingId = order.getTrackingId();
		OrderStatus stage = order.getStatus();
		SecurityContextHolder.getContext()
				.setAuthentication(new UsernamePasswordAuthenticationToken(admin, null, List.of()));
		TenantContext.setTenantId(tenant.getId());
		ExecutorService executor = Executors.newSingleThreadExecutor();

		try {
			Future<?> edit = new TransactionTemplate(transactionManager).execute(tx -> {
				orderService.changeStatus(id, null, null, null, null, stage);
				entityManager.flush();
				Future<?> pending = executor.submit(() -> kind.equals("full")
						? orderService.editExtension(slug, trackingId, request("shirt", "New Name"))
						: orderService.editContactInfo(slug, trackingId, contact("New Name")));
				assertThatThrownBy(() -> pending.get(3, TimeUnit.SECONDS)).isInstanceOf(TimeoutException.class);
				return pending;
			});

			assertThatThrownBy(() -> edit.get(30, TimeUnit.SECONDS))
					.isInstanceOf(ExecutionException.class)
					.hasCauseInstanceOf(OrderNotEditableException.class);
		} finally {
			executor.shutdownNow();
		}

		assertThat(jdbc.queryForMap("SELECT status, name, full_name FROM order_record WHERE id = ?", id))
				.containsEntry("status", "PRINT_READY")
				.containsEntry("name", "jersey")
				.containsEntry("full_name", "Old Name");
	}
}
