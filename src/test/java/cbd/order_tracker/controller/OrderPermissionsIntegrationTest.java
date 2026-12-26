package cbd.order_tracker.controller;

import cbd.order_tracker.config.TenantContext;
import cbd.order_tracker.model.ContactInfo;
import cbd.order_tracker.model.OrderExecutionStatus;
import cbd.order_tracker.model.OrderPriority;
import cbd.order_tracker.model.OrderRecord;
import cbd.order_tracker.model.OrderStatus;
import cbd.order_tracker.model.PaymentMethod;
import cbd.order_tracker.model.Privilege;
import cbd.order_tracker.model.Role;
import cbd.order_tracker.model.Tenant;
import cbd.order_tracker.model.User;
import cbd.order_tracker.model.dto.request.OrderRequestDto;
import cbd.order_tracker.model.dto.request.PaymentRequestDto;
import cbd.order_tracker.model.enums.Feature;
import cbd.order_tracker.repository.OrderRepository;
import cbd.order_tracker.repository.PrivilegeRepository;
import cbd.order_tracker.repository.RolesRepository;
import cbd.order_tracker.repository.TenantRepository;
import cbd.order_tracker.repository.UserRepository;
import cbd.order_tracker.service.JwtService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrderPermissionsIntegrationTest {

	private static final List<String> ALL_PRIVILEGES = List.of("order-create", "order-info-edit", "move-to-print-ready",
			"move-to-printing", "move-to-sewing", "move-to-ship-ready", "move-to-shipped", "move-to-done", "order-pause",
			"order-cancel", "payment-add");

	enum Action {
		CREATE("order-create"),
		EDIT("order-info-edit"),
		MOVE_PENDING("move-to-print-ready"),
		MOVE_DESIGN("move-to-print-ready"),
		MOVE_PRINT_READY("move-to-printing"),
		MOVE_PRINTING("move-to-sewing"),
		MOVE_SEWING("move-to-ship-ready"),
		MOVE_SHIP_READY("move-to-shipped"),
		MOVE_SHIPPED("move-to-done"),
		PAUSE("order-pause"),
		REACTIVATE("order-pause"),
		PAUSE_LEGACY("order-pause"),
		REACTIVATE_LEGACY("order-pause"),
		CANCEL("order-cancel"),
		DELETE("order-cancel"),
		VIEW_PAYMENTS("payment-add"),
		ADD_PAYMENT("payment-add"),
		EDIT_PAYMENT("payment-add"),
		DELETE_PAYMENT("payment-add"),
		EDIT_SHIPMENT("move-to-shipped"),
		COMBINE();

		private final List<String> required;

		Action(String... required) {
			this.required = List.of(required);
		}
	}

	private record Prepared(MockHttpServletRequestBuilder request, Consumer<JsonNode> effect) {
	}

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

	private final Map<String, Privilege> privileges = new HashMap<>();
	private final LocalDate nextWeek = LocalDate.now().plusDays(7);
	private Tenant acme;
	private User companyAdmin;
	private User superadmin;
	private int users;

	@BeforeEach
	void setup() {
		wipe();
		ALL_PRIVILEGES.forEach(name -> privileges.put(name, privilegeRepository.save(new Privilege(name))));
		acme = tenant("Acme", "acme-perm");
		companyAdmin = user(acme, "company_admin", List.of());
		superadmin = new User("Root", "root-perm", "pw");
		superadmin.setSuperadmin(true);
		superadmin = userRepository.save(superadmin);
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

	private Tenant tenant(String name, String slug) {
		Tenant tenant = new Tenant(name, slug);
		tenant.setActive(true);
		tenant.setFeatures(new HashSet<>(Set.of(Feature.ORDERS.getKey())));
		return tenantRepository.save(tenant);
	}

	private User user(Tenant tenant, String roleName, List<String> names) {
		Role role = new Role(roleName);
		role.setPrivileges(names.stream().map(privileges::get).collect(Collectors.toSet()));
		role = rolesRepository.save(role);
		String username = "user-perm-" + users++;
		User user = new User(username, username, "pw");
		user.setTenant(tenant);
		user.setRoles(new HashSet<>(Set.of(role)));
		return userRepository.save(user);
	}

	private User userWith(String... names) {
		return user(acme, "custom-" + users, List.of(names));
	}

	private User userWithout(List<String> excluded) {
		return user(acme, "custom-" + users, ALL_PRIVILEGES.stream().filter(p -> !excluded.contains(p)).toList());
	}

	private OrderRecord order(Tenant tenant, OrderStatus stage, OrderExecutionStatus execution, boolean extension) {
		OrderRequestDto dto = new OrderRequestDto();
		dto.setName("jersey");
		dto.setDescription("blue");
		dto.setSalePrice(new BigDecimal("100"));
		dto.setAcquisitionCost(new BigDecimal("40"));
		dto.setPriority(OrderPriority.MEDIUM);
		dto.setPlannedEndingDate(nextWeek);
		OrderRecord order = new OrderRecord(dto);
		order.setTenant(tenant);
		order.setStatus(stage);
		order.setExecutionStatus(execution);
		order.setExtension(extension);
		PaymentRequestDto payment = new PaymentRequestDto("Pera", new BigDecimal("30"), LocalDate.now(),
				PaymentMethod.CASH, "deposit");
		order.addPayment(payment);
		return orderRepository.save(order);
	}

	private OrderRecord order(OrderStatus stage, OrderExecutionStatus execution) {
		return order(acme, stage, execution, false);
	}

	private OrderRecord order() {
		return order(OrderStatus.SEWING, OrderExecutionStatus.ACTIVE);
	}

	private ResultActions call(User as, MockHttpServletRequestBuilder request) throws Exception {
		Map<String, Object> claims = new HashMap<>();
		claims.put("tenantId", as.getTenant() != null ? as.getTenant().getId() : null);
		claims.put("superadmin", as.isSuperadmin());
		if (as.isSuperadmin()) {
			request.header("X-Tenant-Id", acme.getId());
		}
		return mvc.perform(request.header("Authorization", "Bearer " + jwtService.generateToken(claims, as)));
	}

	private JsonNode json(ResultActions result) throws Exception {
		String body = result.andReturn().getResponse().getContentAsString();
		return body.isEmpty() ? null : mapper.readTree(body);
	}

	private Map<String, List<Map<String, Object>>> snapshot() {
		Map<String, List<Map<String, Object>>> tables = new LinkedHashMap<>();
		for (String table : List.of("order_record", "payment", "order_status_history",
				"order_status_history_related_names", "order_alias_ids", "notification")) {
			List<Map<String, Object>> rows = new ArrayList<>(jdbc.queryForList("SELECT * FROM " + table));
			rows.sort(Comparator.comparing(Object::toString));
			tables.put(table, rows);
		}
		return tables;
	}

	private String column(OrderRecord order, String column) {
		return jdbc.queryForObject("SELECT " + column + " FROM order_record WHERE id = ?", String.class, order.getId());
	}

	private int count(String from) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM " + from, Integer.class);
	}

	private static MockHttpServletRequestBuilder body(MockHttpServletRequestBuilder request, String content) {
		return request.contentType(MediaType.APPLICATION_JSON).content(content);
	}

	private static MockHttpServletRequestBuilder executionStatus(Long id, String target, LocalDate date) {
		String dateField = date == null ? "" : ",\"plannedEndingDate\":\"" + date + "\"";
		return body(put("/api/orders/changeExecutionStatus/" + id),
				"{\"executionStatus\":\"" + target + "\",\"note\":\"because\"" + dateField + "}");
	}

	private static MockHttpServletRequestBuilder move(Long id, OrderStatus stage) {
		return body(post("/api/orders/changeStatus/" + id),
				"{\"expectedStatus\":\"" + stage + "\",\"postalCode\":\"RS1\",\"postalService\":\"post\"}");
	}

	private static String payment(Long id, String amount) {
		return "{\"id\":" + id + ",\"payer\":\"Mika\",\"amount\":" + amount + ",\"paymentDate\":\"" + LocalDate.now()
				+ "\",\"paymentMethod\":\"CASH\"}";
	}

	private Long paymentId(OrderRecord order) {
		return jdbc.queryForObject("SELECT id FROM payment WHERE order_id = ?", Long.class, order.getId());
	}

	private Prepared moveFrom(OrderStatus from) {
		OrderRecord order = order(from, OrderExecutionStatus.ACTIVE);
		return new Prepared(move(order.getId(), from),
				r -> assertThat(column(order, "status")).isEqualTo(from.next().name()));
	}

	private Prepared statusChange(OrderExecutionStatus from, OrderExecutionStatus to,
			Function<Long, MockHttpServletRequestBuilder> request) {
		OrderRecord order = order(OrderStatus.SEWING, from);
		return new Prepared(request.apply(order.getId()),
				r -> assertThat(column(order, "execution_status")).isEqualTo(to.name()));
	}

	private Prepared prepare(Action action) {
		return switch (action) {
			case CREATE -> new Prepared(body(post("/api/orders/create"),
					"{\"name\":\"new\",\"salePrice\":10,\"acquisitionCost\":5}"),
					r -> assertThat(count("order_record WHERE name = 'new'")).isEqualTo(1));
			case EDIT -> {
				OrderRecord order = order();
				yield new Prepared(body(put("/api/orders/" + order.getId()),
						"{\"name\":\"edited\",\"salePrice\":100,\"acquisitionCost\":40}"),
						r -> assertThat(column(order, "name")).isEqualTo("edited"));
			}
			case MOVE_PENDING -> moveFrom(OrderStatus.PENDING);
			case MOVE_DESIGN -> moveFrom(OrderStatus.DESIGN);
			case MOVE_PRINT_READY -> moveFrom(OrderStatus.PRINT_READY);
			case MOVE_PRINTING -> moveFrom(OrderStatus.PRINTING);
			case MOVE_SEWING -> moveFrom(OrderStatus.SEWING);
			case MOVE_SHIP_READY -> moveFrom(OrderStatus.SHIP_READY);
			case MOVE_SHIPPED -> moveFrom(OrderStatus.SHIPPED);
			case PAUSE -> statusChange(OrderExecutionStatus.ACTIVE, OrderExecutionStatus.PAUSED,
					id -> executionStatus(id, "PAUSED", null));
			case REACTIVATE -> statusChange(OrderExecutionStatus.PAUSED, OrderExecutionStatus.ACTIVE,
					id -> executionStatus(id, "ACTIVE", nextWeek));
			case PAUSE_LEGACY -> statusChange(OrderExecutionStatus.ACTIVE, OrderExecutionStatus.PAUSED,
					id -> body(put("/api/orders/pause/" + id), "hold"));
			case REACTIVATE_LEGACY -> statusChange(OrderExecutionStatus.PAUSED, OrderExecutionStatus.ACTIVE,
					id -> body(put("/api/orders/reactivate/" + id), "{\"plannedEndingDate\":\"" + nextWeek + "\"}"));
			case CANCEL -> statusChange(OrderExecutionStatus.ACTIVE, OrderExecutionStatus.CANCELED,
					id -> executionStatus(id, "CANCELED", null));
			case DELETE -> {
				OrderRecord order = order();
				yield new Prepared(delete("/api/orders/delete/" + order.getId()),
						r -> assertThat(count("order_record WHERE deleted = TRUE")).isEqualTo(1));
			}
			case VIEW_PAYMENTS -> {
				OrderRecord order = order();
				yield new Prepared(get("/api/orders/payments/" + order.getId()),
						r -> assertThat(r).extracting(p -> p.get("payer").asText()).containsExactly("Pera"));
			}
			case ADD_PAYMENT -> {
				OrderRecord order = order();
				yield new Prepared(body(post("/api/orders/addPayment/" + order.getId()), payment(null, "5")),
						r -> assertThat(count("payment")).isEqualTo(2));
			}
			case EDIT_PAYMENT -> {
				OrderRecord order = order();
				yield new Prepared(body(put("/api/orders/editPayment/" + order.getId()), payment(paymentId(order), "7")),
						r -> assertThat(count("payment WHERE payer = 'Mika' AND amount = 7")).isEqualTo(1));
			}
			case DELETE_PAYMENT -> {
				OrderRecord order = order();
				yield new Prepared(put("/api/orders/deletePayment/" + order.getId()).param("paymentId",
						paymentId(order).toString()), r -> assertThat(count("payment")).isZero());
			}
			case EDIT_SHIPMENT -> {
				OrderRecord order = order(OrderStatus.SHIPPED, OrderExecutionStatus.ACTIVE);
				yield new Prepared(body(put("/api/orders/editShipmentInfo/" + order.getId()),
						"{\"postalService\":\"bex\",\"postalCode\":\"NEW1\"}"),
						r -> assertThat(column(order, "postal_code")).isEqualTo("NEW1"));
			}
			case COMBINE -> {
				OrderRecord main = order(acme, OrderStatus.PENDING, OrderExecutionStatus.ACTIVE, true);
				OrderRecord other = order(acme, OrderStatus.PENDING, OrderExecutionStatus.ACTIVE, true);
				yield new Prepared(body(post("/api/orders/combineExtensions"),
						combine(main.getId(), other.getId())), r -> {
					assertThat(column(main, "name")).isEqualTo("combined");
					assertThat(column(other, "deleted")).isEqualToIgnoringCase("true");
				});
			}
		};
	}

	private String combine(Long first, Long second) {
		try {
			return "{\"extensionIds\":[" + first + "," + second + "],\"name\":\"combined\",\"description\":\"d\","
					+ "\"contactInfo\":" + mapper.writeValueAsString(contact()) + "}";
		} catch (JsonProcessingException e) {
			throw new IllegalStateException(e);
		}
	}

	private static ContactInfo contact() {
		ContactInfo contact = new ContactInfo();
		contact.setFullName("Ana Anic");
		contact.setPhoneNumber("+381 64 5550000");
		contact.setAddress("Knez Mihailova 1");
		contact.setZipCode("11000");
		contact.setCity("Beograd");
		return contact;
	}

	private void assertSucceeds(Action action, User caller) throws Exception {
		Prepared prepared = prepare(action);
		ResultActions result = call(caller, prepared.request()).andExpect(status().isOk());
		prepared.effect().accept(json(result));
	}

	private void assertRefused(User caller, MockHttpServletRequestBuilder request, int expectedStatus) throws Exception {
		Map<String, List<Map<String, Object>>> before = snapshot();
		call(caller, request).andExpect(status().is(expectedStatus));
		assertThat(snapshot()).isEqualTo(before);
	}

	@ParameterizedTest
	@EnumSource(value = Action.class, mode = EnumSource.Mode.EXCLUDE, names = "COMBINE")
	void userWithExactlyTheRequiredPrivilegeMayAct(Action action) throws Exception {
		assertSucceeds(action, userWith(action.required.toArray(String[]::new)));
	}

	@ParameterizedTest
	@EnumSource(Action.class)
	void userWithEveryOtherPrivilegeIsRefused(Action action) throws Exception {
		Prepared prepared = prepare(action);
		assertRefused(userWithout(action.required), prepared.request(), 403);
	}

	@ParameterizedTest
	@EnumSource(Action.class)
	void companyAdminWithoutPrivilegeRowsMayAct(Action action) throws Exception {
		assertSucceeds(action, companyAdmin);
	}

	@ParameterizedTest
	@EnumSource(Action.class)
	void superadminWithTenantHeaderMayAct(Action action) throws Exception {
		assertSucceeds(action, superadmin);
	}

	@Test
	void orderDetailsHidePaymentsWithoutPaymentAdd() throws Exception {
		OrderRecord order = order();

		JsonNode dto = json(call(userWithout(List.of("payment-add")), get("/api/orders/get/" + order.getId()))
				.andExpect(status().isOk()));

		assertThat(dto.get("payments").isNull()).isTrue();
		assertThat(dto.get("amountLeftToPay").isNull()).isTrue();
	}

	@ParameterizedTest
	@ValueSource(strings = {"payment-add", "company_admin", "superadmin"})
	void orderDetailsIncludePayments(String kind) throws Exception {
		OrderRecord order = order();
		User caller = switch (kind) {
			case "company_admin" -> companyAdmin;
			case "superadmin" -> superadmin;
			default -> userWith(kind);
		};

		JsonNode dto = json(call(caller, get("/api/orders/get/" + order.getId())).andExpect(status().isOk()));

		assertThat(dto.get("payments")).extracting(p -> p.get("payer").asText()).containsExactly("Pera");
		if ("payment-add".equals(kind)) {
			assertThat(dto.get("amountLeftToPay").isNull()).isTrue();
		} else {
			assertThat(dto.get("amountLeftToPay").decimalValue()).isEqualByComparingTo("70");
		}
	}

	@ParameterizedTest
	@CsvSource({"ARCHIVED, PAUSED", "ARCHIVED, ACTIVE", "CANCELED, PAUSED", "CANCELED, ACTIVE"})
	void orderPauseDoesNotAllowChangingAnArchivedOrCanceledOrder(OrderExecutionStatus current, String target)
			throws Exception {
		OrderRecord order = order(OrderStatus.SEWING, current);

		assertRefused(userWith("order-pause"), executionStatus(order.getId(), target, nextWeek), 403);
	}

	@Test
	void settingAnActiveOrderToActiveNeedsOrderPause() throws Exception {
		OrderRecord order = order();
		order.setPausingComment("kept");
		orderRepository.save(order);

		assertRefused(userWithout(List.of("order-pause")), executionStatus(order.getId(), "ACTIVE", null), 403);
		call(userWith("order-pause"), executionStatus(order.getId(), "ACTIVE", null)).andExpect(status().isOk());
	}

	@Test
	void statusChangeWithoutAStatusIsABadRequest() throws Exception {
		OrderRecord order = order();

		assertRefused(companyAdmin, body(put("/api/orders/changeExecutionStatus/" + order.getId()),
				"{\"executionStatus\":null}"), 400);
	}

	@Test
	void movePrivilegeForOneStageDoesNotAllowAnother() throws Exception {
		OrderRecord order = order(OrderStatus.PRINTING, OrderExecutionStatus.ACTIVE);

		assertRefused(userWith("move-to-printing"), move(order.getId(), OrderStatus.PRINTING), 403);
	}

	@ParameterizedTest
	@ValueSource(strings = {"bad payment amount", "printFilesUrl", "unknown payment edit", "unknown payment delete",
			"shipment not shipped", "combine unknown ids", "bad payment edit amount", "reactivate without a date",
			"combine a single order"})
	void refusalComesBeforeBusinessRules(String request) throws Exception {
		OrderRecord order = order();
		Long id = order.getId();
		MockHttpServletRequestBuilder builder = switch (request) {
			case "bad payment amount" -> body(post("/api/orders/addPayment/" + id), payment(null, "-1"));
			case "printFilesUrl" -> body(post("/api/orders/changeStatus/" + id),
					"{\"expectedStatus\":\"SEWING\",\"printFilesUrl\":\"nonsense\"}");
			case "unknown payment edit" -> body(put("/api/orders/editPayment/" + id), payment(999999L, "5"));
			case "unknown payment delete" -> put("/api/orders/deletePayment/" + id).param("paymentId", "999999");
			case "shipment not shipped" -> body(put("/api/orders/editShipmentInfo/" + id),
					"{\"postalService\":\"bex\",\"postalCode\":\"1\"}");
			case "bad payment edit amount" ->
					body(put("/api/orders/editPayment/" + id), payment(paymentId(order), "-1"));
			case "reactivate without a date" ->
					executionStatus(order(OrderStatus.SEWING, OrderExecutionStatus.PAUSED).getId(), "ACTIVE", null);
			case "combine a single order" ->
					body(post("/api/orders/combineExtensions"), "{\"extensionIds\":[" + id + "]}");
			default -> body(post("/api/orders/combineExtensions"), combine(999998L, 999999L));
		};

		assertRefused(userWith(), builder, 403);
	}

	@Test
	void invalidBodyIsStillABadRequest() throws Exception {
		assertRefused(userWith(), body(post("/api/orders/create"), "{\"name\":\"no price\"}"), 400);
	}

	@ParameterizedTest
	@ValueSource(strings = {"edit", "move", "delete", "payments", "add payment"})
	void missingOrderIsNotFound(String request) throws Exception {
		MockHttpServletRequestBuilder builder = switch (request) {
			case "edit" -> body(put("/api/orders/999999"), "{\"name\":\"x\",\"salePrice\":1,\"acquisitionCost\":1}");
			case "move" -> move(999999L, OrderStatus.SEWING);
			case "delete" -> delete("/api/orders/delete/999999");
			case "payments" -> get("/api/orders/payments/999999");
			default -> body(post("/api/orders/addPayment/999999"), payment(null, "5"));
		};

		assertRefused(userWith(), builder, 404);
	}

	@ParameterizedTest
	@ValueSource(booleans = {true, false})
	void orderOfAnotherCompanyIsForbidden(boolean privileged) throws Exception {
		OrderRecord foreign = order(tenant("Other", "other-perm"), OrderStatus.SEWING, OrderExecutionStatus.ACTIVE,
				false);
		User caller = privileged ? userWith("order-cancel") : companyAdmin;

		assertRefused(caller, delete("/api/orders/delete/" + foreign.getId()), 403);
	}

	@Test
	void movingADoneOrderIsStillABadRequest() throws Exception {
		OrderRecord order = order(OrderStatus.DONE, OrderExecutionStatus.ACTIVE);

		assertRefused(userWith(), move(order.getId(), OrderStatus.DONE), 400);
		assertRefused(companyAdmin, move(order.getId(), OrderStatus.DONE), 400);
	}

	@Test
	void refusedMoveCreatesNoNotification() throws Exception {
		OrderRecord refused = order();
		OrderRecord allowed = order();

		assertRefused(userWithout(List.of("move-to-ship-ready")), move(refused.getId(), OrderStatus.SEWING), 403);
		assertThat(count("notification")).isZero();

		call(userWith("move-to-ship-ready"), move(allowed.getId(), OrderStatus.SEWING)).andExpect(status().isOk());
		assertThat(count("notification")).isPositive();
	}
}
