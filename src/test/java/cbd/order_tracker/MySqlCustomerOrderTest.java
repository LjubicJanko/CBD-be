package cbd.order_tracker;

import cbd.order_tracker.config.TenantContext;
import cbd.order_tracker.exceptions.OrderNotEditableException;
import cbd.order_tracker.exceptions.TooManyCustomerOrdersException;
import cbd.order_tracker.model.ContactInfo;
import cbd.order_tracker.model.DesignType;
import cbd.order_tracker.model.DesignVariant;
import cbd.order_tracker.model.FileKind;
import cbd.order_tracker.model.GarmentSize;
import cbd.order_tracker.model.ItemType;
import cbd.order_tracker.model.KitRole;
import cbd.order_tracker.model.OrderStatus;
import cbd.order_tracker.model.Role;
import cbd.order_tracker.model.Sport;
import cbd.order_tracker.model.Tenant;
import cbd.order_tracker.model.User;
import cbd.order_tracker.model.dto.request.CustomDesignEditReqDto;
import cbd.order_tracker.model.dto.request.CustomDesignReqDto;
import cbd.order_tracker.model.dto.request.CustomLineReqDto;
import cbd.order_tracker.model.dto.request.CustomOrderEditReqDto;
import cbd.order_tracker.model.dto.request.CustomOrderReqDto;
import cbd.order_tracker.model.enums.Feature;
import cbd.order_tracker.repository.RolesRepository;
import cbd.order_tracker.repository.TenantRepository;
import cbd.order_tracker.repository.UserRepository;
import cbd.order_tracker.service.CustomOrderService;
import cbd.order_tracker.service.OrderService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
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
class MySqlCustomerOrderTest {

	@Container
	static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0").withCommand("--max_allowed_packet=64M");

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
	private CustomOrderService customOrderService;
	@Autowired
	private OrderService orderService;

	@AfterEach
	void clearContexts() {
		TenantContext.clear();
		SecurityContextHolder.clearContext();
	}

	private Tenant tenant(String slug) {
		Tenant tenant = new Tenant("Acme", slug);
		tenant.setFeatures(Set.of(Feature.CUSTOM_ORDER.getKey(), Feature.ORDERS.getKey()));
		return tenantRepository.save(tenant);
	}

	private static ContactInfo contact() {
		ContactInfo contactInfo = new ContactInfo();
		contactInfo.setFullName("Ana Anic");
		contactInfo.setPhoneNumber("+381 60 123456");
		contactInfo.setAddress("Ulica 1");
		contactInfo.setZipCode("11000");
		contactInfo.setCity("Beograd");
		return contactInfo;
	}

	private static List<CustomLineReqDto> lines(GarmentSize size) {
		CustomLineReqDto line = new CustomLineReqDto();
		line.setSize(size);
		line.setQuantity(1);
		line.setNumber("00");
		return List.of(line);
	}

	private static CustomOrderReqDto order() {
		CustomDesignReqDto design = new CustomDesignReqDto();
		design.setVariant(DesignVariant.HOME);
		design.setKitRole(KitRole.PLAYER);
		design.setLines(lines(GarmentSize.M));
		CustomOrderReqDto order = new CustomOrderReqDto();
		order.setName("FC Test");
		order.setSport(Sport.FOOTBALL);
		order.setItemType(ItemType.JERSEY);
		order.setDesignType(DesignType.CUSTOM);
		order.setDesignBrief("b".repeat(2000));
		order.setDesigns(List.of(design));
		order.setContactInfo(contact());
		return order;
	}

	private static CustomOrderEditReqDto edit(GarmentSize size) {
		CustomDesignEditReqDto design = new CustomDesignEditReqDto();
		design.setVariant(DesignVariant.HOME);
		design.setKitRole(KitRole.PLAYER);
		design.setLines(lines(size));
		CustomOrderEditReqDto edit = new CustomOrderEditReqDto();
		edit.setName("Renamed " + size);
		edit.setDesignBrief("new brief");
		edit.setDesigns(List.of(design));
		edit.setContactInfo(contact());
		return edit;
	}

	private long idOf(String trackingId) {
		return jdbc.queryForObject("SELECT id FROM order_record WHERE tracking_id = ?", Long.class, trackingId);
	}

	private List<String> sizesOf(long orderId) {
		return jdbc.queryForList("SELECT l.size FROM custom_order_line l JOIN custom_order_design d ON d.id = l.design_id"
				+ " JOIN custom_order c ON c.id = d.custom_order_id WHERE c.order_id = ?", String.class, orderId);
	}

	@Test
	void aLargeFileRoundTripsAndTheSchemaRefusesDuplicates() {
		Tenant tenant = tenant("mysql-files");
		byte[] bytes = new byte[1024 * 1024];
		bytes[0] = (byte) 0xFF;
		bytes[1] = (byte) 0xD8;
		bytes[2] = (byte) 0xFF;
		bytes[bytes.length - 1] = 42;

		String trackingId = customOrderService.create(tenant.getSlug(), order(),
				new MockMultipartFile("logo", bytes), null).trackingId();
		long id = idOf(trackingId);
		TenantContext.setTenantId(tenant.getId());

		assertThat(orderService.getCustomOrderFile(id, FileKind.LOGO).bytes()).isEqualTo(bytes);
		assertThatThrownBy(() -> jdbc.update("INSERT INTO custom_order_design (custom_order_id, variant, kit_role)"
				+ " SELECT id, 'HOME', 'PLAYER' FROM custom_order WHERE order_id = ?", id))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbc.update("INSERT INTO custom_order_file (order_id, kind, content_type, size_bytes, bytes)"
				+ " VALUES (?, 'LOGO', 'image/png', 1, 'x')", id))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void theDailyLimitCountsDeletedOrders() {
		Tenant tenant = tenant("mysql-limit");
		for (int i = 0; i < 30; i++) {
			customOrderService.create(tenant.getSlug(), order(), null, null);
		}
		jdbc.update("UPDATE order_record SET deleted = 1 WHERE tenant_id = ?", tenant.getId());

		assertThatThrownBy(() -> customOrderService.create(tenant.getSlug(), order(), null, null))
				.isInstanceOf(TooManyCustomerOrdersException.class);
	}

	@Test
	void customerEditWaitingOnAnApprovalIsRefusedAndTheApprovedOrderIsUnchanged() {
		Tenant tenant = tenant("mysql-approval");
		User admin = new User("Admin", "admin-mysql-custom", "pw");
		admin.setTenant(tenant);
		admin.setRoles(Set.of(rolesRepository.findAll().stream()
				.filter(role -> "company_admin".equals(role.getName()))
				.findFirst()
				.orElseGet(() -> rolesRepository.save(new Role("company_admin")))));
		admin = userRepository.save(admin);
		String trackingId = customOrderService.create(tenant.getSlug(), order(), null, null).trackingId();
		long id = idOf(trackingId);
		SecurityContextHolder.getContext()
				.setAuthentication(new UsernamePasswordAuthenticationToken(admin, null, List.of()));
		TenantContext.setTenantId(tenant.getId());
		ExecutorService executor = Executors.newSingleThreadExecutor();

		try {
			Future<?> edit = new TransactionTemplate(transactionManager).execute(tx -> {
				orderService.changeStatus(id, null, null, null, null, OrderStatus.PENDING);
				entityManager.flush();
				Future<?> pending = executor.submit(
						() -> customOrderService.edit(tenant.getSlug(), trackingId, edit(GarmentSize.XL)));
				assertThatThrownBy(() -> pending.get(3, TimeUnit.SECONDS)).isInstanceOf(TimeoutException.class);
				return pending;
			});

			assertThatThrownBy(() -> edit.get(30, TimeUnit.SECONDS))
					.isInstanceOf(ExecutionException.class)
					.hasCauseInstanceOf(OrderNotEditableException.class);
		} finally {
			executor.shutdownNow();
		}

		assertThat(jdbc.queryForMap("SELECT status, name FROM order_record WHERE id = ?", id))
				.containsEntry("status", "DESIGN")
				.containsEntry("name", "FC Test");
		assertThat(sizesOf(id)).containsExactly("M");
	}

	@Test
	void customerEditWaitingOnAnotherCustomerEditReplacesItsLines() throws Exception {
		Tenant tenant = tenant("mysql-edits");
		String trackingId = customOrderService.create(tenant.getSlug(), order(), null, null).trackingId();
		long id = idOf(trackingId);
		ExecutorService executor = Executors.newSingleThreadExecutor();

		try {
			Future<?> second = new TransactionTemplate(transactionManager).execute(tx -> {
				customOrderService.edit(tenant.getSlug(), trackingId, edit(GarmentSize.L));
				entityManager.flush();
				Future<?> pending = executor.submit(
						() -> customOrderService.edit(tenant.getSlug(), trackingId, edit(GarmentSize.XL)));
				assertThatThrownBy(() -> pending.get(3, TimeUnit.SECONDS)).isInstanceOf(TimeoutException.class);
				return pending;
			});

			second.get(30, TimeUnit.SECONDS);
		} finally {
			executor.shutdownNow();
		}

		assertThat(sizesOf(id)).containsExactly("XL");
	}
}
