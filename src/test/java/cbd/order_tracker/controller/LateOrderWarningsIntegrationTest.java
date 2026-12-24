package cbd.order_tracker.controller;

import cbd.order_tracker.StoppedClock;
import cbd.order_tracker.config.TenantContext;
import cbd.order_tracker.model.DeadlineStatus;
import cbd.order_tracker.model.Notification;
import cbd.order_tracker.model.NotificationActorType;
import cbd.order_tracker.model.NotificationType;
import cbd.order_tracker.model.OrderExecutionStatus;
import cbd.order_tracker.model.OrderPriority;
import cbd.order_tracker.model.OrderRecord;
import cbd.order_tracker.model.OrderStatus;
import cbd.order_tracker.model.Privilege;
import cbd.order_tracker.model.Role;
import cbd.order_tracker.model.Tenant;
import cbd.order_tracker.model.User;
import cbd.order_tracker.model.dto.request.OrderRequestDto;
import cbd.order_tracker.model.enums.Feature;
import cbd.order_tracker.repository.NotificationRepository;
import cbd.order_tracker.repository.OrderRepository;
import cbd.order_tracker.repository.PrivilegeRepository;
import cbd.order_tracker.repository.RolesRepository;
import cbd.order_tracker.repository.TenantRepository;
import cbd.order_tracker.repository.UserRepository;
import cbd.order_tracker.service.DeadlineAlertService;
import cbd.order_tracker.service.JwtService;
import cbd.order_tracker.service.NotificationService;
import cbd.order_tracker.util.OrderMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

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
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class LateOrderWarningsIntegrationTest {

	@Autowired
	private MockMvc mvc;
	@Autowired
	private ObjectMapper mapper;
	@Autowired
	private JwtService jwtService;
	@Autowired
	private JdbcTemplate jdbc;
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
	private NotificationRepository notificationRepository;
	@Autowired
	private NotificationService notificationService;
	@Autowired
	private DeadlineAlertService deadlineAlertService;

	private final LocalDate today = DeadlineStatus.today();
	private final Map<String, Privilege> privileges = new HashMap<>();
	private Tenant acme;
	private User admin;
	private User maker;
	private User designer;
	private User doneOnly;
	private User root;

	@BeforeEach
	void setup() {
		wipe();
		privileges.clear();
		acme = tenant("Acme", "acme-late", true, Feature.ORDERS.getKey());
		for (String name : List.of("move-to-print-ready", "move-to-printing", "move-to-sewing", "move-to-ship-ready",
				"move-to-shipped", "move-to-done")) {
			privileges.put(name, privilegeRepository.save(new Privilege(name)));
		}
		admin = user("admin", acme, role("company_admin", privileges.keySet().toArray(String[]::new)));
		maker = user("maker", acme, role("manufacturer", "move-to-printing", "move-to-sewing", "move-to-ship-ready",
				"move-to-shipped"));
		designer = user("designer", acme, role("designer", "move-to-print-ready"));
		doneOnly = user("closer", acme, role("closer", "move-to-done"));
		root = new User("Root", "root-late", "pw");
		root.setSuperadmin(true);
		root = userRepository.save(root);
	}

	@AfterEach
	void cleanup() {
		TenantContext.clear();
		wipe();
	}

	private void wipe() {
		for (String table : List.of("notification", "notification_preference", "order_status_history_related_names",
				"order_status_history", "order_alias_ids", "payment", "order_record", "users_roles", "users",
				"roles_privileges", "role", "privilege", "tenant")) {
			jdbc.update("DELETE FROM " + table);
		}
	}

	private Tenant tenant(String name, String slug, boolean active, String... features) {
		Tenant tenant = new Tenant(name, slug);
		tenant.setActive(active);
		tenant.setFeatures(new HashSet<>(Arrays.asList(features)));
		return tenantRepository.save(tenant);
	}

	private Role role(String name, String... names) {
		Role role = new Role(name);
		role.setPrivileges(Arrays.stream(names).map(privileges::get).collect(Collectors.toSet()));
		return rolesRepository.save(role);
	}

	private User user(String username, Tenant tenant, Role role) {
		User user = new User(username, username + "-late", "pw");
		user.setTenant(tenant);
		user.setRoles(new HashSet<>(Set.of(role)));
		return userRepository.save(user);
	}

	private OrderRecord order(String name, LocalDate date, OrderStatus orderStatus, OrderExecutionStatus execution,
			Tenant tenant) {
		OrderRequestDto dto = new OrderRequestDto();
		dto.setName(name);
		dto.setSalePrice(new BigDecimal("100"));
		dto.setAcquisitionCost(new BigDecimal("40"));
		dto.setPlannedEndingDate(date);
		dto.setPriority(OrderPriority.MEDIUM);
		OrderRecord order = new OrderRecord(dto);
		order.setTenant(tenant);
		order.setStatus(orderStatus);
		order.setExecutionStatus(execution);
		return orderRepository.save(order);
	}

	private OrderRecord order(String name, LocalDate date) {
		return order(name, date, OrderStatus.SEWING, OrderExecutionStatus.ACTIVE, acme);
	}

	private void redate(OrderRecord order, LocalDate date) {
		jdbc.update("UPDATE order_record SET planned_ending_date = ? WHERE id = ?", date, order.getId());
	}

	private List<OrderRecord> ineligibleOrders() {
		List<OrderRecord> orders = new ArrayList<>();
		orders.add(order("undated", null));
		orders.add(order("paused", today.minusDays(1), OrderStatus.SEWING, OrderExecutionStatus.PAUSED, acme));
		orders.add(order("canceled", today.minusDays(1), OrderStatus.SEWING, OrderExecutionStatus.CANCELED, acme));
		orders.add(order("archived", today.minusDays(1), OrderStatus.SEWING, OrderExecutionStatus.ARCHIVED, acme));
		orders.add(order("shipped", today.minusDays(1), OrderStatus.SHIPPED, OrderExecutionStatus.ACTIVE, acme));
		orders.add(order("done", today.minusDays(1), OrderStatus.DONE, OrderExecutionStatus.ACTIVE, acme));
		OrderRecord deleted = order("deleted", today.minusDays(1));
		deleted.setDeleted(true);
		orders.add(orderRepository.save(deleted));
		orders.add(order("far", today.plusDays(4)));
		return orders;
	}

	private ResultActions call(User as, MockHttpServletRequestBuilder request) throws Exception {
		Map<String, Object> claims = new HashMap<>();
		claims.put("tenantId", as.getTenant() != null ? as.getTenant().getId() : null);
		claims.put("superadmin", as.isSuperadmin());
		return mvc.perform(request.header("Authorization", "Bearer " + jwtService.generateToken(claims, as)));
	}

	private JsonNode json(ResultActions result) throws Exception {
		return mapper.readTree(result.andReturn().getResponse().getContentAsString());
	}

	private List<String> names(String query) throws Exception {
		List<String> names = new ArrayList<>();
		json(call(admin, get("/api/orders/fetchPageable?page=0&perPage=50" + query)).andExpect(status().isOk()))
				.get("data").forEach(row -> names.add(row.get("name").asText()));
		return names;
	}

	private List<Notification> rowsFor(OrderRecord order) {
		return notificationRepository.findAll().stream().filter(n -> n.getOrderId().equals(order.getId())).toList();
	}

	private List<Integer> recipientsOf(OrderRecord order) {
		return rowsFor(order).stream().map(Notification::getUserId).toList();
	}

	private LocalDate claimed(OrderRecord order, String column) {
		return jdbc.queryForObject("SELECT " + column + " FROM order_record WHERE id = ?", LocalDate.class, order.getId());
	}

	@Test
	void orderResponsesCarryTheDeadlineStatus() throws Exception {
		OrderRecord late = order("late", today.minusDays(1));
		OrderRecord far = order("far", today.plusDays(4));

		assertThat(json(call(admin, get("/api/orders/get/" + late.getId())).andExpect(status().isOk()))
				.get("deadlineStatus").asText()).isEqualTo("LATE");
		assertThat(json(call(admin, get("/api/orders/get/" + far.getId())).andExpect(status().isOk()))
				.get("deadlineStatus").isNull()).isTrue();
		assertThat(OrderMapper.toOverviewDto(late).getDeadlineStatus()).isEqualTo(DeadlineStatus.LATE);
		JsonNode rows = json(call(admin, get("/api/orders/fetchPageable?page=0&perPage=50")).andExpect(status().isOk()))
				.get("data");
		assertThat(rows).extracting(r -> r.get("name").asText(), r -> r.get("deadlineStatus").asText())
				.containsExactlyInAnyOrder(tuple("late", "LATE"), tuple("far", "null"));
	}

	@Test
	void deadlineOnlyListsLateAndAtRiskByDateThenIdIgnoringExecutionStatusesAndSort() throws Exception {
		order("soon", today.plusDays(3));
		order("today-a", today);
		order("late", today.minusDays(5));
		order("today-b", today);
		ineligibleOrders();

		assertThat(names("&deadlineOnly=true&executionStatuses=ARCHIVED&sortCriteria=creation-date&sort=desc"))
				.containsExactly("late", "today-a", "today-b", "soon");
		assertThat(json(call(admin, get("/api/orders/fetchPageable?page=1&perPage=3&deadlineOnly=true"))
				.andExpect(status().isOk())).get("totalElements").asLong()).isEqualTo(4);
	}

	@Test
	void deadlineOnlyStillAppliesSearchStatusAndPriority() throws Exception {
		order("jersey match", today);
		order("other", today);
		order("jersey design", today, OrderStatus.DESIGN, OrderExecutionStatus.ACTIVE, acme);
		OrderRecord urgent = order("jersey urgent", today);
		urgent.setPriority(OrderPriority.HIGH);
		orderRepository.save(urgent);
		order("jersey far", today.plusDays(10));

		assertThat(names("&deadlineOnly=true&searchTerm=jersey&statuses=SEWING&priorities=MEDIUM"))
				.containsExactly("jersey match");
	}

	@ParameterizedTest
	@EnumSource(value = OrderStatus.class, names = {"SHIPPED", "DONE"})
	void deadlineOnlyFilteredByAFinishedStatusIsEmpty(OrderStatus finished) throws Exception {
		order("finished", today.minusDays(1), finished, OrderExecutionStatus.ACTIVE, acme);
		order("late", today.minusDays(1));

		assertThat(names("&deadlineOnly=true&statuses=" + finished)).isEmpty();
	}

	@Test
	void withoutDeadlineOnlyTheListingIsUnchanged() throws Exception {
		order("far", today.plusDays(30));
		order("paused", null, OrderStatus.SEWING, OrderExecutionStatus.PAUSED, acme);
		order("archived", today, OrderStatus.SEWING, OrderExecutionStatus.ARCHIVED, acme);

		assertThat(names("&sortCriteria=expected-date&sort=asc")).containsExactly("far", "paused");
	}

	@Test
	void theRuleTheListTheCountsAndTheJobAgree() throws Exception {
		List<OrderRecord> orders = new ArrayList<>();
		for (OrderStatus stage : OrderStatus.values()) {
			for (OrderExecutionStatus execution : OrderExecutionStatus.values()) {
				for (int offset : new int[] {-1, 0, 3, 4}) {
					orders.add(order(stage + "/" + execution + "/" + offset, today.plusDays(offset), stage, execution, acme));
				}
			}
		}
		List<String> expected = orders.stream()
				.filter(o -> DeadlineStatus.of(o.getPlannedEndingDate(), o.getStatus(), o.getExecutionStatus(), today) != null)
				.map(OrderRecord::getName).toList();
		long late = orders.stream().filter(o -> DeadlineStatus.of(o.getPlannedEndingDate(), o.getStatus(),
				o.getExecutionStatus(), today) == DeadlineStatus.LATE).count();

		assertThat(names("&deadlineOnly=true")).containsExactlyInAnyOrderElementsOf(expected);
		JsonNode counts = json(call(admin, get("/api/orders/deadlineCounts")).andExpect(status().isOk()));
		assertThat(counts.get("late").asLong()).isEqualTo(late);
		assertThat(counts.get("atRisk").asLong()).isEqualTo(expected.size() - late);
		assertThat(deadlineAlertService.sendDueAlerts(today)).isEqualTo(expected.size());
	}

	@Test
	void countsCoverTheWholeTenantAndIgnoreListFilters() throws Exception {
		order("l1", today.minusDays(1));
		order("l2", today.minusDays(9));
		order("r1", today);
		order("r2", today.plusDays(1));
		order("r3", today.plusDays(3));
		ineligibleOrders();
		Tenant other = tenant("Other", "other-late", true, Feature.ORDERS.getKey());
		order("foreign", today.minusDays(1), OrderStatus.SEWING, OrderExecutionStatus.ACTIVE, other);

		JsonNode counts = json(call(admin, get("/api/orders/deadlineCounts?searchTerm=l1&statuses=DONE"))
				.andExpect(status().isOk()));

		assertThat(counts).isEqualTo(mapper.readTree("{\"late\":2,\"atRisk\":3}"));
		assertThat(names("&deadlineOnly=true")).doesNotContain("foreign");
	}

	@Test
	void theListAndTheCountsTakeTodayFromBelgrade() throws Exception {
		LocalDate belgradeToday = LocalDate.parse("2001-01-01");
		order("yesterday", belgradeToday.minusDays(1));
		order("window edge", belgradeToday.plusDays(3));
		order("beyond", belgradeToday.plusDays(4));

		try (var ignored = StoppedClock.at("2000-12-31T23:30:00Z")) {
			assertThat(names("&deadlineOnly=true")).containsExactly("yesterday", "window edge");
			assertThat(json(call(admin, get("/api/orders/deadlineCounts")).andExpect(status().isOk())))
					.isEqualTo(mapper.readTree("{\"late\":1,\"atRisk\":1}"));
		}
	}

	@Test
	void countsAreZeroWhenNothingIsDue() throws Exception {
		assertThat(json(call(admin, get("/api/orders/deadlineCounts")).andExpect(status().isOk())))
				.isEqualTo(mapper.readTree("{\"late\":0,\"atRisk\":0}"));
	}

	@Test
	void countsWithoutTheOrdersFeatureOrATenantContextAreForbidden() throws Exception {
		Tenant plain = tenant("Plain", "plain-late", true, Feature.BANNERS.getKey());
		User plainAdmin = user("plain", plain, rolesRepository.findByName("company_admin").orElseThrow());

		call(plainAdmin, get("/api/orders/deadlineCounts")).andExpect(status().isForbidden());
		call(root, get("/api/orders/deadlineCounts")).andExpect(status().isForbidden());
	}

	private List<String> preferenceTypes(User user) throws Exception {
		List<String> types = new ArrayList<>();
		json(call(user, get("/api/notifications/preferences")).andExpect(status().isOk()))
				.forEach(p -> types.add(p.get("type").asText()));
		return types;
	}

	@Test
	void deadlinePreferencesAreListedOnlyForThoseWhoCanReceiveThem() throws Exception {
		assertThat(preferenceTypes(admin)).contains("ORDER_AT_RISK", "ORDER_LATE");
		assertThat(preferenceTypes(maker)).contains("ORDER_AT_RISK", "ORDER_LATE");
		assertThat(preferenceTypes(designer)).contains("ORDER_AT_RISK", "ORDER_LATE");
		User shipper = user("shipper", acme, role("shipper", "move-to-shipped"));
		assertThat(preferenceTypes(shipper)).contains("ORDER_AT_RISK", "ORDER_LATE");
		assertThat(preferenceTypes(doneOnly)).isNotEmpty().doesNotContain("ORDER_AT_RISK", "ORDER_LATE");
	}

	@ParameterizedTest
	@ValueSource(strings = {"ORDER_AT_RISK", "ORDER_LATE"})
	void sendingAnUnreceivableDeadlinePreferenceIs400(String type) throws Exception {
		call(doneOnly, put("/api/notifications/preferences").contentType(MediaType.APPLICATION_JSON)
				.content("[{\"type\":\"" + type + "\",\"enabled\":false}]")).andExpect(status().isBadRequest());
	}

	@Test
	void onlyActiveTenantsWithTheOrdersFeatureAreProcessed() {
		Tenant inactive = tenant("Gone", "gone-late", false, Feature.ORDERS.getKey());
		Tenant featureless = tenant("Plain", "plain-late", true, Feature.BANNERS.getKey());
		OrderRecord skippedInactive = order("a", today, OrderStatus.SEWING, OrderExecutionStatus.ACTIVE, inactive);
		OrderRecord skippedFeature = order("b", today, OrderStatus.SEWING, OrderExecutionStatus.ACTIVE, featureless);
		OrderRecord processed = order("c", today);

		assertThat(deadlineAlertService.sendDueAlerts(today)).isEqualTo(1);

		assertThat(claimed(processed, "at_risk_alerted_for")).isEqualTo(today);
		assertThat(claimed(skippedInactive, "at_risk_alerted_for")).isNull();
		assertThat(claimed(skippedFeature, "at_risk_alerted_for")).isNull();
		assertThat(notificationRepository.findAll()).extracting(Notification::getOrderId).containsOnly(processed.getId());
	}

	@Test
	void eachDeadlineStateGetsOnlyItsOwnTypeWithTheOrderNameAndDueDate() throws Exception {
		OrderRecord late = order("late jersey", today.minusDays(1));
		OrderRecord atRisk = order("soon jersey", today.plusDays(2));

		deadlineAlertService.sendDueAlerts(today);

		assertThat(rowsFor(late)).extracting(Notification::getType).containsOnly(NotificationType.ORDER_LATE);
		assertThat(rowsFor(atRisk)).extracting(Notification::getType).containsOnly(NotificationType.ORDER_AT_RISK);
		assertThat(rowsFor(late)).allSatisfy(n -> {
			assertThat(n.getActorType()).isEqualTo(NotificationActorType.SYSTEM);
			assertThat(n.getDueDate()).isEqualTo(today.minusDays(1));
		});
		JsonNode listed = json(call(maker, get("/api/notifications")).andExpect(status().isOk())).get("data");
		for (JsonNode n : listed) {
			assertThat(n.get("actorType").asText()).isEqualTo("SYSTEM");
			assertThat(n.get("actorName").isNull()).isTrue();
			assertThat(n.get("historyId").isNull()).isTrue();
			assertThat(n.get("customerName").isNull()).isTrue();
			assertThat(n.get("customerPhone").isNull()).isTrue();
		}
		assertThat(listed).extracting(n -> n.get("orderName").asText(), n -> n.get("dueDate").asText())
				.containsExactlyInAnyOrder(tuple("late jersey", today.minusDays(1).toString()),
						tuple("soon jersey", today.plusDays(2).toString()));
	}

	@Test
	void recipientsAreAdminsAndThoseWhoCanMoveTheOrderUnlessTheyOptedOut() throws Exception {
		User admin2 = user("admin2", acme, rolesRepository.findByName("company_admin").orElseThrow());
		User optedOut = user("quiet", acme, rolesRepository.findByName("company_admin").orElseThrow());
		call(optedOut, put("/api/notifications/preferences").contentType(MediaType.APPLICATION_JSON)
				.content("[{\"type\":\"ORDER_LATE\",\"enabled\":false}]")).andExpect(status().isOk());
		OrderRecord sewing = order("sewing", today.minusDays(1));
		OrderRecord design = order("design", today.minusDays(1), OrderStatus.DESIGN, OrderExecutionStatus.ACTIVE, acme);
		OrderRecord soon = order("soon", today);

		deadlineAlertService.sendDueAlerts(today);

		assertThat(recipientsOf(sewing)).containsExactlyInAnyOrder(admin.getId(), admin2.getId(), maker.getId());
		assertThat(recipientsOf(design)).containsExactlyInAnyOrder(admin.getId(), admin2.getId(), designer.getId());
		assertThat(recipientsOf(soon)).contains(optedOut.getId());
	}

	@Test
	void alertsReachOnlyUsersOfTheOrdersTenant() {
		Tenant beta = tenant("Beta", "beta-late", true, Feature.ORDERS.getKey());
		User betaAdmin = user("beta", beta, rolesRepository.findByName("company_admin").orElseThrow());
		OrderRecord acmeOrder = order("acme jersey", today.minusDays(1));
		OrderRecord betaOrder = order("beta jersey", today.minusDays(1), OrderStatus.SEWING, OrderExecutionStatus.ACTIVE,
				beta);

		assertThat(deadlineAlertService.sendDueAlerts(today)).isEqualTo(2);

		assertThat(recipientsOf(acmeOrder)).containsExactlyInAnyOrder(admin.getId(), maker.getId());
		assertThat(recipientsOf(betaOrder)).containsExactly(betaAdmin.getId());
	}

	@Test
	void aClaimIsRecordedEvenWhenNobodyReceivesTheAlert() {
		Tenant empty = tenant("Empty", "empty-late", true, Feature.ORDERS.getKey());
		OrderRecord order = order("lonely", today.minusDays(1), OrderStatus.SEWING, OrderExecutionStatus.ACTIVE, empty);

		assertThat(deadlineAlertService.sendDueAlerts(today)).isEqualTo(1);

		assertThat(claimed(order, "late_alerted_for")).isEqualTo(today.minusDays(1));
		assertThat(rowsFor(order)).isEmpty();
	}

	@Test
	void anOrderIsAlertedOncePerTypeAndPlannedDate() {
		OrderRecord order = order("jersey", today.plusDays(1));

		deadlineAlertService.sendDueAlerts(today);
		int first = rowsFor(order).size();
		assertThat(deadlineAlertService.sendDueAlerts(today)).isZero();
		assertThat(rowsFor(order)).hasSize(first).isNotEmpty();

		redate(order, today.plusDays(2));
		assertThat(deadlineAlertService.sendDueAlerts(today)).isEqualTo(1);
		assertThat(rowsFor(order)).hasSize(2 * first);
	}

	@Test
	void anAlertForAnOlderDateRepeatsOnlyIfTheDateInBetweenWasAlerted() {
		OrderRecord alerted = order("b alerted", today);
		OrderRecord skipped = order("b not alerted", today);
		deadlineAlertService.sendDueAlerts(today);
		int perEvent = rowsFor(alerted).size();

		redate(alerted, today.plusDays(1));
		redate(skipped, today.plusDays(20));
		deadlineAlertService.sendDueAlerts(today);
		redate(alerted, today);
		redate(skipped, today);
		deadlineAlertService.sendDueAlerts(today);

		assertThat(rowsFor(alerted)).hasSize(3 * perEvent);
		assertThat(rowsFor(skipped)).hasSize(perEvent);
	}

	@Test
	void theOldNotificationStaysWhenTheOrderIsShippedOrRedated() {
		OrderRecord shipped = order("shipped later", today.minusDays(1));
		OrderRecord redated = order("redated later", today.minusDays(1));
		deadlineAlertService.sendDueAlerts(today);
		int perOrder = rowsFor(shipped).size();

		jdbc.update("UPDATE order_record SET status = 'SHIPPED' WHERE id = ?", shipped.getId());
		redate(redated, today.plusDays(30));
		deadlineAlertService.sendDueAlerts(today);

		assertThat(rowsFor(shipped)).hasSize(perOrder).isNotEmpty();
		assertThat(rowsFor(redated)).hasSize(perOrder);
	}

	@Test
	void anOrderThatWentLateWhileTheJobWasDownGetsOnlyTheLateAlert() {
		OrderRecord order = order("missed", today.minusDays(1));

		deadlineAlertService.sendDueAlerts(today);

		assertThat(rowsFor(order)).extracting(Notification::getType).containsOnly(NotificationType.ORDER_LATE);
		assertThat(claimed(order, "at_risk_alerted_for")).isNull();
	}

	@Test
	void aClaimForADateThatChangedSinceTheReadMatchesNothing() {
		OrderRecord order = order("moved", today);
		redate(order, today.plusDays(2));

		assertThat(notificationService.alertDeadline(order.getId(), today, NotificationType.ORDER_AT_RISK)).isFalse();
		assertThat(rowsFor(order)).isEmpty();
		assertThat(claimed(order, "at_risk_alerted_for")).isNull();

		deadlineAlertService.sendDueAlerts(today);
		assertThat(claimed(order, "at_risk_alerted_for")).isEqualTo(today.plusDays(2));
	}

	@Test
	void aLateClaimForADateThatChangedSinceTheReadMatchesNothing() {
		OrderRecord order = order("moved", today.minusDays(2));
		redate(order, today.minusDays(3));

		assertThat(notificationService.alertDeadline(order.getId(), today.minusDays(2), NotificationType.ORDER_LATE))
				.isFalse();
		assertThat(rowsFor(order)).isEmpty();
		assertThat(claimed(order, "late_alerted_for")).isNull();
	}

	@Test
	void aLateOrderMovedToAnotherPastDateIsAlertedAgain() {
		OrderRecord order = order("jersey", today.minusDays(2));
		deadlineAlertService.sendDueAlerts(today);
		int first = rowsFor(order).size();

		redate(order, today.minusDays(1));

		assertThat(deadlineAlertService.sendDueAlerts(today)).isEqualTo(1);
		assertThat(rowsFor(order)).hasSize(2 * first).isNotEmpty();
		assertThat(claimed(order, "late_alerted_for")).isEqualTo(today.minusDays(1));
	}

	@ParameterizedTest
	@EnumSource(value = NotificationType.class, names = {"ORDER_AT_RISK", "ORDER_LATE"})
	void anOrderThatStoppedBeingEligibleSinceTheReadIsNotClaimed(NotificationType type) {
		for (OrderRecord order : ineligibleOrders()) {
			if (order.getPlannedEndingDate() != null && !order.getName().equals("far")) {
				assertThat(notificationService.alertDeadline(order.getId(), order.getPlannedEndingDate(), type))
						.as(order.getName()).isFalse();
			}
		}
		assertThat(notificationRepository.findAll()).isEmpty();
	}

	@Test
	void aFailingOrderIsRolledBackAloneAndTheOthersAreStillProcessed() {
		OrderRecord broken = order("broken", today.minusDays(2));
		OrderRecord fine = order("fine", today.minusDays(1));
		jdbc.execute("ALTER TABLE notification ADD CONSTRAINT reject_broken CHECK (order_name <> 'broken')");
		try {
			assertThat(deadlineAlertService.sendDueAlerts(today)).isEqualTo(1);
		} finally {
			jdbc.execute("ALTER TABLE notification DROP CONSTRAINT reject_broken");
		}

		assertThat(claimed(broken, "late_alerted_for")).isNull();
		assertThat(rowsFor(broken)).isEmpty();
		assertThat(claimed(fine, "late_alerted_for")).isEqualTo(today.minusDays(1));
		assertThat(rowsFor(fine)).isNotEmpty();
	}

	@Test
	void insertingAndSavingAnOrderNeverWritesTheAlertedColumns() {
		OrderRecord order = order("jersey", today);
		order.setLateAlertedFor(today);
		order.setAtRiskAlertedFor(today);
		OrderRecord inserted = order("fresh", today);
		orderRepository.save(order);

		assertThat(claimed(order, "late_alerted_for")).isNull();
		assertThat(claimed(order, "at_risk_alerted_for")).isNull();

		deadlineAlertService.sendDueAlerts(today);
		inserted.setName("renamed");
		orderRepository.save(inserted);
		assertThat(claimed(inserted, "at_risk_alerted_for")).isEqualTo(today);
	}

	@Test
	void anOrderSeededAsAlreadyAlertedIsListedButNotAlerted() throws Exception {
		OrderRecord old = order("old", today.minusDays(30));
		jdbc.update("UPDATE order_record SET late_alerted_for = planned_ending_date WHERE id = ?", old.getId());

		assertThat(deadlineAlertService.sendDueAlerts(today)).isZero();

		assertThat(rowsFor(old)).isEmpty();
		assertThat(names("&deadlineOnly=true")).containsExactly("old");
	}

	@Test
	void deadlineNotificationsAreRemovedByThePurgeAfter30Days() {
		OrderRecord order = order("jersey", today);
		deadlineAlertService.sendDueAlerts(today);
		jdbc.update("UPDATE notification SET created_at = ?", LocalDateTime.now().minusDays(31));

		assertThat(notificationService.purgeExpired()).isPositive();

		assertThat(rowsFor(order)).isEmpty();
	}
}
