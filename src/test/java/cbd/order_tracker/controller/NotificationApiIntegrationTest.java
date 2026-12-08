package cbd.order_tracker.controller;

import cbd.order_tracker.config.TenantContext;
import cbd.order_tracker.model.ContactInfo;
import cbd.order_tracker.model.Notification;
import cbd.order_tracker.model.NotificationActorType;
import cbd.order_tracker.model.NotificationType;
import cbd.order_tracker.model.OrderExecutionStatus;
import cbd.order_tracker.model.OrderRecord;
import cbd.order_tracker.model.OrderStatus;
import cbd.order_tracker.model.OrderStatusHistory;
import cbd.order_tracker.model.Privilege;
import cbd.order_tracker.model.Role;
import cbd.order_tracker.model.Tenant;
import cbd.order_tracker.model.User;
import cbd.order_tracker.model.dto.request.OrderRequestDto;
import cbd.order_tracker.model.enums.Feature;
import cbd.order_tracker.repository.NotificationRepository;
import cbd.order_tracker.repository.OrderRepository;
import cbd.order_tracker.repository.OrderStatusHistoryRepository;
import cbd.order_tracker.repository.PrivilegeRepository;
import cbd.order_tracker.repository.RolesRepository;
import cbd.order_tracker.repository.TenantRepository;
import cbd.order_tracker.repository.UserRepository;
import cbd.order_tracker.service.JwtService;
import cbd.order_tracker.service.NotificationService;
import cbd.order_tracker.service.OrderService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Order change notifications end to end: real security filter chain (JWT), controllers, services,
 * Spring Data queries and transactions, on the in-memory test database.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class NotificationApiIntegrationTest {

	@Autowired
	private MockMvc mvc;
	@Autowired
	private ObjectMapper mapper;
	@Autowired
	private JwtService jwtService;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private PlatformTransactionManager transactionManager;
	@Autowired
	private TenantRepository tenantRepository;
	@Autowired
	private RolesRepository rolesRepository;
	@Autowired
	private PrivilegeRepository privilegeRepository;
	@Autowired
	private UserRepository userRepository;
	@Autowired
	private OrderRepository orderRepository;
	@Autowired
	private OrderStatusHistoryRepository historyRepository;
	@Autowired
	private NotificationRepository notificationRepository;
	@Autowired
	private NotificationService notificationService;
	@Autowired
	private OrderService orderService;
	@Autowired
	private EntityManagerFactory entityManagerFactory;

	private Tenant acme;
	private Tenant other;
	private User admin1;
	private User admin2;
	private User maker;
	private User mgr;
	private User otherAdmin;
	private User root;

	@BeforeEach
	void setup() {
		wipe();
		acme = tenant("Acme", "acme-notif");
		other = tenant("Other", "other-notif");
		Map<String, Privilege> privileges = new HashMap<>();
		for (String name : List.of("move-to-print-ready", "move-to-printing", "move-to-sewing", "move-to-ship-ready",
				"move-to-shipped", "move-to-done", "order-cancel", "order-pause", "attendance-check-in")) {
			privileges.put(name, privilegeRepository.save(new Privilege(name)));
		}
		Role admin = role("company_admin", privileges, "move-to-print-ready", "move-to-printing", "move-to-sewing",
				"move-to-ship-ready", "move-to-shipped", "move-to-done", "order-cancel", "order-pause");
		Role manufacturer = role("manufacturer", privileges, "move-to-printing", "move-to-sewing",
				"move-to-ship-ready", "move-to-shipped", "order-pause");
		Role manager = role("manager", privileges, "attendance-check-in");
		admin1 = user("admin1", "Admin One", acme, admin);
		admin2 = user("admin2", "Admin Two", acme, admin);
		maker = user("maker", "Maker", acme, manufacturer);
		mgr = user("mgr", "Manager", acme, manager);
		otherAdmin = user("otherAdmin", "Other Admin", other, admin);
		root = new User("Root", "root-notif", "pw");
		root.setSuperadmin(true);
		root = userRepository.save(root);
	}

	@AfterEach
	void cleanup() {
		TenantContext.clear();
		SecurityContextHolder.clearContext();
		wipe();
	}

	private void wipe() {
		for (String table : List.of("notification", "notification_preference", "order_status_history_related_names",
				"order_status_history", "order_alias_ids", "payment", "order_record", "users_roles", "users",
				"roles_privileges", "role", "privilege", "tenant")) {
			jdbc.update("DELETE FROM " + table);
		}
	}

	// ---------------------------------------------------------------- fixtures

	private Tenant tenant(String name, String slug) {
		Tenant t = new Tenant(name, slug);
		t.setFeatures(new HashSet<>(Set.of(Feature.ORDERS.getKey(), Feature.ORDER_EXTENSION.getKey())));
		return tenantRepository.save(t);
	}

	private Role role(String name, Map<String, Privilege> all, String... privileges) {
		Role role = new Role(name);
		role.setPrivileges(Arrays.stream(privileges).map(all::get).collect(Collectors.toSet()));
		return rolesRepository.save(role);
	}

	private User user(String username, String fullName, Tenant tenant, Role role) {
		User u = new User(fullName, username, "pw");
		u.setTenant(tenant);
		u.setRoles(new HashSet<>(Set.of(role)));
		return userRepository.save(u);
	}

	private OrderRecord order(String name, OrderStatus status, Tenant tenant) {
		OrderRequestDto dto = new OrderRequestDto();
		dto.setName(name);
		dto.setSalePrice(new BigDecimal("100"));
		dto.setAcquisitionCost(new BigDecimal("40"));
		dto.setPlannedEndingDate(LocalDate.now().plusDays(10));
		OrderRecord r = new OrderRecord(dto);
		r.setTenant(tenant);
		r.setStatus(status);
		r.getStatusHistory().get(0).setStatus(status);
		return orderRepository.save(r);
	}

	private String token(User user) {
		Map<String, Object> claims = new HashMap<>();
		claims.put("tenantId", user.getTenant() != null ? user.getTenant().getId() : null);
		claims.put("superadmin", user.isSuperadmin());
		return jwtService.generateToken(claims, user);
	}

	private ResultActions call(User as, MockHttpServletRequestBuilder request) throws Exception {
		return mvc.perform(request.header("Authorization", "Bearer " + token(as)));
	}

	private JsonNode json(ResultActions result) throws Exception {
		return mapper.readTree(result.andReturn().getResponse().getContentAsString());
	}

	private JsonNode list(User as, String query) throws Exception {
		return json(call(as, get("/api/notifications" + query)).andExpect(status().isOk())).get("data");
	}

	private long unreadCount(User as) throws Exception {
		return json(call(as, get("/api/notifications/unread-count")).andExpect(status().isOk())).get("count").asLong();
	}

	private List<Notification> rowsOf(User user) {
		return notificationRepository.findAll().stream().filter(n -> n.getUserId().equals(user.getId())).toList();
	}

	private Long historyIdOf(OrderRecord order, OrderStatus status) {
		return historyRepository.findByOrderId(order.getId()).stream()
				.filter(h -> h.getStatus() == status)
				.map(OrderStatusHistory::getId)
				.max(Long::compare).orElseThrow();
	}

	private void moveForward(User as, OrderRecord order) throws Exception {
		call(as, post("/api/orders/changeStatus/" + order.getId()).contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isOk());
	}

	// ---------------------------------------------------------------- scenarios

	@Test
	void adminMoveNotifiesOtherAdminsAndStageHoldersOnlyWithinTheTenant() throws Exception {
		OrderRecord jersey = order("Jersey", OrderStatus.DESIGN, acme);

		moveForward(admin1, jersey);

		JsonNode forAdmin2 = list(admin2, "");
		assertThat(forAdmin2).hasSize(1);
		JsonNode n = forAdmin2.get(0);
		assertThat(n.get("type").asText()).isEqualTo("STATUS_CHANGED");
		assertThat(n.get("orderId").asLong()).isEqualTo(jersey.getId());
		assertThat(n.get("orderName").asText()).isEqualTo("Jersey");
		assertThat(n.get("fromStatus").asText()).isEqualTo("DESIGN");
		assertThat(n.get("toStatus").asText()).isEqualTo("PRINT_READY");
		assertThat(n.get("historyId").asLong()).isEqualTo(historyIdOf(jersey, OrderStatus.PRINT_READY));
		assertThat(n.get("actorType").asText()).isEqualTo("STAFF");
		assertThat(n.get("actorName").asText()).isEqualTo("Admin One");
		assertThat(n.get("read").asBoolean()).isFalse();
		assertThat(list(maker, "")).hasSize(1);
		assertThat(list(admin1, "")).isEmpty();
		assertThat(list(mgr, "")).isEmpty();
		assertThat(list(otherAdmin, "")).isEmpty();
		assertThat(rowsOf(otherAdmin)).isEmpty();
	}

	@Test
	void nonAdminMoveNotifiesAdminsOnly() throws Exception {
		User maker2 = user("maker2", "Maker Two", acme, maker.getRoles().iterator().next());
		OrderRecord jersey = order("Jersey", OrderStatus.PRINTING, acme);

		moveForward(maker, jersey);

		assertThat(list(maker2, "")).isEmpty();
		assertThat(list(admin1, "").get(0).get("actorName").asText()).isEqualTo("Maker");
		assertThat(list(admin2, "").get(0).get("actorName").asText()).isEqualTo("Maker");
	}

	@Test
	void pausingAnOrderInAStageNotifiesItsHolders() throws Exception {
		OrderRecord jersey = order("Jersey", OrderStatus.SEWING, acme);

		call(admin1, put("/api/orders/changeExecutionStatus/" + jersey.getId()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"executionStatus\":\"PAUSED\",\"note\":\"fabric\"}")).andExpect(status().isOk());

		JsonNode n = list(maker, "").get(0);
		assertThat(n.get("type").asText()).isEqualTo("EXECUTION_STATUS_CHANGED");
		assertThat(n.get("fromExecutionStatus").asText()).isEqualTo("ACTIVE");
		assertThat(n.get("executionStatus").asText()).isEqualTo("PAUSED");
		Long pausedRow = historyRepository.findByOrderId(jersey.getId()).stream()
				.filter(h -> h.getExecutionStatus() == OrderExecutionStatus.PAUSED)
				.findFirst().orElseThrow().getId();
		assertThat(n.get("historyId").asLong()).isEqualTo(pausedRow);
		assertThat(list(admin2, "")).hasSize(1);
	}

	private static final String EXTENSION_BODY = """
			{"name":"Jersey ext","description":"10 kom","contactInfo":{"fullName":"Petar Petrovic",
			 "phoneNumber":"+381 64 5550000","address":"Knez Mihailova 1","zipCode":"11000","city":"Beograd"}}
			""";

	private JsonNode requestExtension(String body) throws Exception {
		return json(mvc.perform(post("/api/orderExtend/acme-notif/create").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isOk()));
	}

	@Test
	void customerExtensionRequestNotifiesAdminsWithNameAndPhoneButNeverTheAddress() throws Exception {
		requestExtension(EXTENSION_BODY);

		for (User admin : List.of(admin1, admin2)) {
			String raw = call(admin, get("/api/notifications")).andExpect(status().isOk())
					.andReturn().getResponse().getContentAsString();
			JsonNode n = mapper.readTree(raw).get("data").get(0);
			assertThat(n.get("type").asText()).isEqualTo("EXTENSION_REQUESTED");
			assertThat(n.get("actorType").asText()).isEqualTo("CUSTOMER");
			assertThat(n.get("actorName").isNull()).isTrue();
			assertThat(n.get("orderName").asText()).isEqualTo("Jersey ext");
			assertThat(n.get("customerName").asText()).isEqualTo("Petar Petrovic");
			assertThat(n.get("customerPhone").asText()).isEqualTo("+381 64 5550000");
			OrderRecord created = orderRepository.findById(n.get("orderId").asLong()).orElseThrow();
			assertThat(n.get("historyId").asLong()).isEqualTo(historyIdOf(created, OrderStatus.PENDING));
			assertThat(raw).doesNotContain("Knez", "11000", "Beograd", "address", "city", "zip");
		}
		assertThat(list(maker, "")).isEmpty();
		assertThat(rowsOf(otherAdmin)).isEmpty();
	}

	@Test
	void nonAdminRecipientNeverSeesTheCustomerContact() throws Exception {
		Role designerRole = role("designer", privilegeRepository.findAll().stream()
				.collect(Collectors.toMap(Privilege::getName, p -> p)), "move-to-print-ready");
		User designer = user("designer", "Designer", acme, designerRole);

		requestExtension(EXTENSION_BODY);

		String raw = call(designer, get("/api/notifications")).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		JsonNode n = mapper.readTree(raw).get("data").get(0);
		assertThat(n.get("type").asText()).isEqualTo("EXTENSION_REQUESTED");
		assertThat(n.has("customerName")).isTrue();
		assertThat(n.get("customerName").isNull()).isTrue();
		assertThat(n.get("customerPhone").isNull()).isTrue();
		assertThat(raw).doesNotContain("Petar", "5550000");
	}

	@Test
	void customerContactEditsAreReflected() throws Exception {
		String trackingId = requestExtension(EXTENSION_BODY).get("trackingId").asText();

		mvc.perform(put("/api/orderExtend/acme-notif/editContactInfo/" + trackingId).contentType(MediaType.APPLICATION_JSON)
				.content("{\"fullName\":\"Petar Jovanovic\",\"phoneNumber\":\"+381 63 1112222\"}"))
				.andExpect(status().isOk());

		JsonNode n = list(admin1, "").get(0);
		assertThat(n.get("customerName").asText()).isEqualTo("Petar Jovanovic");
		assertThat(n.get("customerPhone").asText()).isEqualTo("+381 63 1112222");
	}

	@Test
	void softDeletedExtensionStillResolvesItsOwnContact() throws Exception {
		requestExtension(EXTENSION_BODY);
		requestExtension(EXTENSION_BODY.replace("Petar Petrovic", "Ana Anic").replace("5550000", "7770000"));
		List<Long> extensionIds = notificationRepository.findAll().stream()
				.filter(n -> n.getUserId().equals(admin1.getId()))
				.map(Notification::getOrderId).sorted().toList();
		Long mainId = extensionIds.get(0);
		Long combinedAwayId = extensionIds.get(1);

		call(admin2, post("/api/orders/combineExtensions").contentType(MediaType.APPLICATION_JSON)
				.content("{\"extensionIds\":[" + mainId + "," + combinedAwayId + "],\"name\":\"Combined\"}"))
				.andExpect(status().isOk());
		assertThat(orderRepository.findById(combinedAwayId)).isEmpty();

		JsonNode page = list(admin1, "");
		JsonNode combinedAway = null;
		for (JsonNode n : page) {
			if ("EXTENSION_REQUESTED".equals(n.get("type").asText()) && n.get("orderId").asLong() == combinedAwayId) {
				combinedAway = n;
			}
		}
		assertThat(combinedAway).isNotNull();
		assertThat(combinedAway.get("customerName").asText()).isEqualTo("Ana Anic");
		assertThat(combinedAway.get("customerPhone").asText()).isEqualTo("+381 64 7770000");
	}

	@Test
	void anotherTenantsOrderIsNeverRead() throws Exception {
		OrderRecord foreign = order("Foreign", OrderStatus.PENDING, other);
		ContactInfo contact = new ContactInfo();
		contact.setFullName("Foreign Customer");
		contact.setPhoneNumber("+381 11 9999999");
		foreign.setContactInfo(contact);
		orderRepository.save(foreign);
		Notification n = new Notification();
		n.setTenantId(acme.getId());
		n.setUserId(admin1.getId());
		n.setType(NotificationType.EXTENSION_REQUESTED);
		n.setOrderId(foreign.getId());
		n.setOrderName("Foreign");
		n.setActorType(NotificationActorType.CUSTOMER);
		n.setCreatedAt(LocalDateTime.now());
		notificationRepository.save(n);

		JsonNode listed = list(admin1, "").get(0);

		assertThat(listed.get("customerName").isNull()).isTrue();
		assertThat(listed.get("customerPhone").isNull()).isTrue();
	}

	private void seedExtensionRequestsFor(User user, int count) {
		List<Notification> rows = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			OrderRecord order = order("Ext " + i, OrderStatus.PENDING, acme);
			ContactInfo contact = new ContactInfo();
			contact.setFullName("Customer " + i);
			contact.setPhoneNumber("+381 " + i);
			order.setContactInfo(contact);
			orderRepository.save(order);
			Notification n = new Notification();
			n.setTenantId(acme.getId());
			n.setUserId(user.getId());
			n.setType(NotificationType.EXTENSION_REQUESTED);
			n.setOrderId(order.getId());
			n.setOrderName(order.getName());
			n.setActorType(NotificationActorType.CUSTOMER);
			n.setCreatedAt(LocalDateTime.now().minusMinutes(i));
			rows.add(n);
		}
		notificationRepository.saveAll(rows);
	}

	/** SQL statements run while listing one full page (a full page also runs Spring Data's count query). */
	private long statementsToList(User as, int perPage) throws Exception {
		Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		statistics.setStatisticsEnabled(true);
		statistics.clear();
		JsonNode page = list(as, "?perPage=" + perPage);
		long statements = statistics.getPrepareStatementCount();
		statistics.setStatisticsEnabled(false);
		assertThat(page).hasSize(perPage)
				.allSatisfy(n -> assertThat(n.get("customerName").isNull()).isFalse());
		return statements;
	}

	@Test
	void customerContactsOfAPageAreLoadedWithOneQuery() throws Exception {
		seedExtensionRequestsFor(admin1, 2);
		long forOne = statementsToList(admin1, 1);
		seedExtensionRequestsFor(admin2, 21);
		long forTwenty = statementsToList(admin2, 20);

		assertThat(forTwenty).isEqualTo(forOne);
	}

	@Test
	void combiningExtensionsNotifiesOtherAdmins() throws Exception {
		OrderRecord main = order("Ext A", OrderStatus.PENDING, acme);
		main.setExtension(true);
		orderRepository.save(main);
		OrderRecord second = order("Ext B", OrderStatus.PENDING, acme);
		second.setExtension(true);
		orderRepository.save(second);

		call(admin1, post("/api/orders/combineExtensions").contentType(MediaType.APPLICATION_JSON)
				.content("{\"extensionIds\":[" + main.getId() + "," + second.getId() + "],\"name\":\"Combined\"}"))
				.andExpect(status().isOk());

		JsonNode n = list(admin2, "").get(0);
		assertThat(n.get("type").asText()).isEqualTo("EXTENSIONS_COMBINED");
		assertThat(n.get("orderId").asLong()).isEqualTo(main.getId());
		assertThat(n.get("historyId").isNull()).isFalse();
		assertThat(list(admin1, "")).isEmpty();
	}

	@Test
	void rolledBackChangeCreatesNoNotification() {
		OrderRecord jersey = order("Jersey", OrderStatus.DESIGN, acme);
		User principal = userRepository.findByUsernameWithRolesAndPrivileges("admin1").orElseThrow();
		SecurityContextHolder.getContext().setAuthentication(
				new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
		TenantContext.setTenantId(acme.getId());

		assertThatThrownBy(() -> new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
			orderService.changeStatus(jersey.getId(), null, null, null, null);
			assertThat(notificationRepository.count()).isPositive();
			throw new IllegalStateException("later step failed");
		})).isInstanceOf(IllegalStateException.class);

		assertThat(notificationRepository.count()).isZero();
	}

	@Test
	void disabledPreferenceSuppressesThatTypeOnly() throws Exception {
		call(admin2, put("/api/notifications/preferences").contentType(MediaType.APPLICATION_JSON)
				.content("[{\"type\":\"STATUS_CHANGED\",\"enabled\":false}]")).andExpect(status().isOk());
		OrderRecord moved = order("Moved", OrderStatus.DESIGN, acme);
		OrderRecord paused = order("Paused", OrderStatus.SEWING, acme);

		moveForward(admin1, moved);
		call(admin1, put("/api/orders/changeExecutionStatus/" + paused.getId()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"executionStatus\":\"PAUSED\"}")).andExpect(status().isOk());

		JsonNode forAdmin2 = list(admin2, "");
		assertThat(forAdmin2).hasSize(1);
		assertThat(forAdmin2.get(0).get("type").asText()).isEqualTo("EXECUTION_STATUS_CHANGED");
		JsonNode prefs = json(call(admin2, get("/api/notifications/preferences")).andExpect(status().isOk()));
		assertThat(prefs).hasSize(4);
		for (JsonNode p : prefs) {
			assertThat(p.get("enabled").asBoolean()).isEqualTo(!"STATUS_CHANGED".equals(p.get("type").asText()));
		}
	}

	@Test
	void preferencesListOnlyReceivableTypes() throws Exception {
		assertThat(json(call(admin1, get("/api/notifications/preferences")).andExpect(status().isOk())))
				.extracting(p -> p.get("type").asText())
				.containsExactly("EXTENSION_REQUESTED", "STATUS_CHANGED", "EXECUTION_STATUS_CHANGED", "EXTENSIONS_COMBINED");
		assertThat(json(call(maker, get("/api/notifications/preferences")).andExpect(status().isOk())))
				.extracting(p -> p.get("type").asText())
				.containsExactly("STATUS_CHANGED", "EXECUTION_STATUS_CHANGED");
		assertThat(json(call(mgr, get("/api/notifications/preferences")).andExpect(status().isOk()))).isEmpty();
	}

	@Test
	void updatingAPreferenceTheUserCannotReceiveIs400() throws Exception {
		call(maker, put("/api/notifications/preferences").contentType(MediaType.APPLICATION_JSON)
				.content("[{\"type\":\"EXTENSION_REQUESTED\",\"enabled\":false}]")).andExpect(status().isBadRequest());
	}

	private List<Notification> seedFor(User user, int count) {
		List<Notification> rows = new ArrayList<>();
		LocalDateTime t = LocalDateTime.now().minusHours(1);
		for (int i = 0; i < count; i++) {
			Notification n = new Notification();
			n.setTenantId(acme.getId());
			n.setUserId(user.getId());
			n.setType(NotificationType.STATUS_CHANGED);
			n.setOrderId(1L);
			n.setOrderName("Order " + i);
			n.setActorType(NotificationActorType.STAFF);
			n.setActorName("Admin One");
			n.setCreatedAt(t.plusMinutes(i));
			rows.add(n);
		}
		return notificationRepository.saveAll(rows);
	}

	@Test
	void listingUnreadCountReadFlagsAndDeletes() throws Exception {
		List<Notification> rows = seedFor(admin2, 3);
		Notification oldest = rows.get(0);
		Notification middle = rows.get(1);
		Notification newest = rows.get(2);
		call(admin2, patch("/api/notifications/" + middle.getId() + "/read").contentType(MediaType.APPLICATION_JSON)
				.content("{\"read\":true}")).andExpect(status().isNoContent());

		// listing is newest first, paged, filterable by unread
		JsonNode page = json(call(admin2, get("/api/notifications?unreadOnly=true&page=0&perPage=20")).andExpect(status().isOk()));
		assertThat(page.get("data")).extracting(n -> n.get("id").asLong()).containsExactly(newest.getId(), oldest.getId());
		assertThat(page.get("page").asInt()).isZero();
		assertThat(page.get("perPage").asInt()).isEqualTo(20);
		assertThat(page.get("total").asInt()).isEqualTo(1);
		assertThat(page.get("totalElements").asLong()).isEqualTo(2);
		JsonNode paged = json(call(admin2, get("/api/notifications?page=1&perPage=2")).andExpect(status().isOk()));
		assertThat(paged.get("data")).extracting(n -> n.get("id").asLong()).containsExactly(oldest.getId());
		assertThat(paged.get("total").asInt()).isEqualTo(2);

		// unread count
		assertThat(unreadCount(admin2)).isEqualTo(2);

		// mark read and unread
		call(admin2, patch("/api/notifications/" + newest.getId() + "/read").contentType(MediaType.APPLICATION_JSON)
				.content("{\"read\":true}")).andExpect(status().isNoContent());
		assertThat(unreadCount(admin2)).isEqualTo(1);
		call(admin2, patch("/api/notifications/" + newest.getId() + "/read").contentType(MediaType.APPLICATION_JSON)
				.content("{\"read\":false}")).andExpect(status().isNoContent());
		assertThat(unreadCount(admin2)).isEqualTo(2);

		// another user's notification is not found and nothing changes
		call(admin1, patch("/api/notifications/" + newest.getId() + "/read").contentType(MediaType.APPLICATION_JSON)
				.content("{\"read\":true}")).andExpect(status().isNotFound());
		call(admin1, delete("/api/notifications/" + newest.getId())).andExpect(status().isNotFound());
		call(otherAdmin, delete("/api/notifications/" + newest.getId())).andExpect(status().isNotFound());
		assertThat(unreadCount(admin2)).isEqualTo(2);
		assertThat(notificationRepository.findById(newest.getId())).isPresent();

		// delete one, then all read
		call(admin2, delete("/api/notifications/" + oldest.getId())).andExpect(status().isNoContent());
		assertThat(notificationRepository.findById(oldest.getId())).isEmpty();
		call(admin2, delete("/api/notifications?readOnly=true")).andExpect(status().isNoContent());
		assertThat(rowsOf(admin2)).extracting(Notification::getId).containsExactly(newest.getId());

		// mark all read
		call(admin2, post("/api/notifications/read-all")).andExpect(status().isNoContent());
		assertThat(unreadCount(admin2)).isZero();
	}

	@Test
	void readAllAndDeleteReadOnlyTouchTheCurrentUser() throws Exception {
		seedFor(admin1, 2);
		seedFor(admin2, 1);

		call(admin2, post("/api/notifications/read-all")).andExpect(status().isNoContent());
		call(admin2, delete("/api/notifications?readOnly=true")).andExpect(status().isNoContent());

		assertThat(rowsOf(admin2)).isEmpty();
		assertThat(unreadCount(admin1)).isEqualTo(2);
	}

	@Test
	void invalidPagingIs400() throws Exception {
		call(admin2, get("/api/notifications?perPage=0")).andExpect(status().isBadRequest());
		call(admin2, get("/api/notifications?perPage=101")).andExpect(status().isBadRequest());
		call(admin2, get("/api/notifications?page=-1")).andExpect(status().isBadRequest());
	}

	@Test
	void unauthenticatedAccessIsRejected() throws Exception {
		// The app has no authentication entry point configured, so Spring Security answers 403 for every
		// protected endpoint called without a token (same as /api/orders/**).
		mvc.perform(get("/api/notifications")).andExpect(status().isForbidden());
		mvc.perform(get("/api/notifications/unread-count")).andExpect(status().isForbidden());
		mvc.perform(get("/api/orders/get")).andExpect(status().isForbidden());
	}

	@Test
	void superadminWithoutTenantGetsNothing() throws Exception {
		seedFor(admin2, 1);

		JsonNode page = json(call(root, get("/api/notifications")).andExpect(status().isOk()));
		assertThat(page.get("data")).isEmpty();
		assertThat(page.get("totalElements").asLong()).isZero();
		assertThat(unreadCount(root)).isZero();
		assertThat(json(call(root, get("/api/notifications/preferences")).andExpect(status().isOk()))).isEmpty();
	}

	@Test
	void purgeRemovesNotificationsOlderThan30Days() {
		List<Notification> rows = seedFor(admin2, 2);
		rows.get(0).setCreatedAt(LocalDateTime.now().minusDays(31));
		rows.get(1).setCreatedAt(LocalDateTime.now().minusDays(29));
		notificationRepository.saveAll(rows);

		assertThat(notificationService.purgeExpired()).isEqualTo(1);

		assertThat(notificationRepository.findAll()).extracting(Notification::getId).containsExactly(rows.get(1).getId());
	}
}
