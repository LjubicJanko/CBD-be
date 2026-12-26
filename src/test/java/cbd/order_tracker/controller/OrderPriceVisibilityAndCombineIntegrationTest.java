package cbd.order_tracker.controller;

import cbd.order_tracker.config.TenantContext;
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
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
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
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrderPriceVisibilityAndCombineIntegrationTest {

	private static final List<String> ALL_PRIVILEGES = List.of("order-create", "order-info-edit", "move-to-print-ready",
			"move-to-printing", "move-to-sewing", "move-to-ship-ready", "move-to-shipped", "move-to-done", "order-pause",
			"order-cancel", "payment-add");
	private static final List<String> PRICE_FIELDS = List.of("salePrice", "salePriceWithTax", "priceDifference",
			"amountLeftToPay");
	private static final List<String> CONTACT_FIELDS = List.of("fullName", "phoneNumber", "address", "zipCode", "city");
	private static final String AMOUNT_COLUMNS = "acquisition_cost, sale_price, sale_price_with_tax, price_difference, "
			+ "amount_paid, amount_left_to_pay, amount_left_to_pay_with_tax";

	enum Endpoint {
		DETAILS, ORDER_LIST, PAGED_LIST, DEADLINE_LIST, SEARCH, CREATE, EDIT, MOVE, PAUSE, SHIPMENT_EDIT, ADD_PAYMENT,
		EDIT_PAYMENT, DELETE_PAYMENT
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
	private int users;

	@BeforeEach
	void setup() {
		wipe();
		ALL_PRIVILEGES.forEach(name -> privileges.put(name, privilegeRepository.save(new Privilege(name))));
		Tenant tenant = new Tenant("Acme", "acme-price");
		tenant.setActive(true);
		tenant.setFeatures(new HashSet<>(Set.of(Feature.ORDERS.getKey(), Feature.ORDER_EXTENSION.getKey())));
		acme = tenantRepository.save(tenant);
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

	private User user(String roleName, List<String> names) {
		Role role = new Role(roleName);
		role.setPrivileges(names.stream().map(privileges::get).collect(Collectors.toSet()));
		role = rolesRepository.save(role);
		String username = "user-price-" + users++;
		User user = new User(username, username, "pw");
		user.setTenant(acme);
		user.setRoles(new HashSet<>(Set.of(role)));
		return userRepository.save(user);
	}

	private User nonAdmin() {
		return user("custom-" + users, ALL_PRIVILEGES);
	}

	private User admin(String kind) {
		if ("superadmin".equals(kind)) {
			User superadmin = new User("Root", "root-price-" + users++, "pw");
			superadmin.setSuperadmin(true);
			return userRepository.save(superadmin);
		}
		return user("company_admin", List.of());
	}

	private OrderRecord order(OrderStatus stage, boolean legalEntity, LocalDate plannedEndingDate, boolean extension) {
		OrderRequestDto dto = new OrderRequestDto();
		dto.setName("jersey");
		dto.setDescription("blue");
		dto.setSalePrice(new BigDecimal("100"));
		dto.setAcquisitionCost(new BigDecimal("40"));
		dto.setPriority(OrderPriority.MEDIUM);
		dto.setPlannedEndingDate(plannedEndingDate);
		dto.setLegalEntity(legalEntity);
		OrderRecord order = new OrderRecord(dto);
		order.setTenant(acme);
		order.setStatus(stage);
		order.setExtension(extension);
		order.addPayment(new PaymentRequestDto("Pera", new BigDecimal("30"), LocalDate.now(), PaymentMethod.CASH,
				"deposit"));
		return orderRepository.save(order);
	}

	private OrderRecord order(boolean legalEntity) {
		return order(OrderStatus.SEWING, legalEntity, nextWeek, false);
	}

	private OrderRecord extensionRequest() {
		return order(OrderStatus.PENDING, false, nextWeek, true);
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
		return mapper.readTree(result.andReturn().getResponse().getContentAsString());
	}

	private JsonNode ok(User as, MockHttpServletRequestBuilder request) throws Exception {
		return json(call(as, request).andExpect(status().isOk()));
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

	private JsonNode assertRefused(User caller, MockHttpServletRequestBuilder request, int expectedStatus)
			throws Exception {
		Map<String, List<Map<String, Object>>> before = snapshot();
		JsonNode body = json(call(caller, request).andExpect(status().is(expectedStatus)));
		assertThat(snapshot()).isEqualTo(before);
		return body;
	}

	private Map<String, Object> amounts(OrderRecord order) {
		return jdbc.queryForMap("SELECT " + AMOUNT_COLUMNS + " FROM order_record WHERE id = ?", order.getId());
	}

	private String column(OrderRecord order, String column) {
		return jdbc.queryForObject("SELECT " + column + " FROM order_record WHERE id = ?", String.class, order.getId());
	}

	private static void assertAmount(Map<String, Object> amounts, String column, String expected) {
		assertThat((BigDecimal) amounts.get(column)).as(column).isEqualByComparingTo(expected);
	}

	private static void assertNumber(JsonNode node, String field, String expected) {
		assertThat(node.hasNonNull(field)).as(field).isTrue();
		assertThat(node.get(field).decimalValue()).as(field).isEqualByComparingTo(expected);
	}

	private static MockHttpServletRequestBuilder body(MockHttpServletRequestBuilder request, String content) {
		return request.contentType(MediaType.APPLICATION_JSON).content(content);
	}

	private static MockHttpServletRequestBuilder edit(OrderRecord order, String name, String acquisitionCost,
			String salePriceProperty) {
		return body(put("/api/orders/" + order.getId()), "{\"name\":\"" + name + "\",\"description\":\"blue\","
				+ "\"acquisitionCost\":" + acquisitionCost + salePriceProperty + "}");
	}

	private static String payment(Long id, String amount) {
		return "{\"id\":" + id + ",\"payer\":\"Mika\",\"amount\":" + amount + ",\"paymentDate\":\"" + LocalDate.now()
				+ "\",\"paymentMethod\":\"CASH\"}";
	}

	private Long paymentId(OrderRecord order) {
		return jdbc.queryForObject("SELECT MIN(id) FROM payment WHERE order_id = ?", Long.class, order.getId());
	}

	private record Response(JsonNode order, List<String> priceFields, Map<String, String> expected) {
	}

	private Response call(Endpoint endpoint, User caller, boolean legalEntity) throws Exception {
		Map<String, String> expected = new HashMap<>(Map.of("salePrice", "100", "salePriceWithTax", "120",
				"priceDifference", "60", "amountLeftToPay", legalEntity ? "90" : "70"));
		List<String> overview = List.of("amountLeftToPay");
		return switch (endpoint) {
			case DETAILS -> new Response(ok(caller, get("/api/orders/get/" + order(legalEntity).getId())),
					PRICE_FIELDS, expected);
			case ORDER_LIST -> {
				order(legalEntity);
				yield new Response(ok(caller, get("/api/orders/get")).get(0), PRICE_FIELDS, expected);
			}
			case PAGED_LIST -> {
				order(legalEntity);
				yield new Response(ok(caller, get("/api/orders/fetchPageable?page=0&perPage=10")).get("data").get(0),
						overview, expected);
			}
			case DEADLINE_LIST -> {
				order(OrderStatus.SEWING, legalEntity, LocalDate.now().minusDays(3), false);
				yield new Response(ok(caller, get("/api/orders/fetchPageable?page=0&perPage=10&deadlineOnly=true"))
						.get("data").get(0), overview, expected);
			}
			case SEARCH -> {
				order(legalEntity);
				yield new Response(ok(caller, get("/api/orders/search?page=0&perPage=10&searchTerm=jersey"))
						.get("data").get(0), overview, expected);
			}
			case CREATE -> new Response(ok(caller, body(post("/api/orders/create"),
					"{\"name\":\"new\",\"salePrice\":100,\"acquisitionCost\":40,\"legalEntity\":" + legalEntity + "}")),
					PRICE_FIELDS, with(expected, "amountLeftToPay", legalEntity ? "120" : "100"));
			case EDIT -> new Response(ok(caller, edit(order(legalEntity), "edited", "40",
					",\"salePrice\":100,\"legalEntity\":" + legalEntity)), PRICE_FIELDS, expected);
			case MOVE -> new Response(ok(caller, body(post("/api/orders/changeStatus/" + order(legalEntity).getId()),
					"{\"expectedStatus\":\"SEWING\"}")), PRICE_FIELDS, expected);
			case PAUSE -> new Response(ok(caller, body(
					put("/api/orders/changeExecutionStatus/" + order(legalEntity).getId()),
					"{\"executionStatus\":\"PAUSED\"}")), PRICE_FIELDS, expected);
			case SHIPMENT_EDIT -> {
				OrderRecord order = order(OrderStatus.SHIPPED, legalEntity, nextWeek, false);
				yield new Response(ok(caller, body(put("/api/orders/editShipmentInfo/" + order.getId()),
						"{\"postalService\":\"bex\",\"postalCode\":\"NEW1\"}")), PRICE_FIELDS, expected);
			}
			case ADD_PAYMENT -> new Response(ok(caller, body(
					post("/api/orders/addPayment/" + order(legalEntity).getId()), payment(null, "5"))),
					overview, with(expected, "amountLeftToPay", legalEntity ? "85" : "65"));
			case EDIT_PAYMENT -> {
				OrderRecord order = order(legalEntity);
				yield new Response(ok(caller, body(put("/api/orders/editPayment/" + order.getId()),
						payment(paymentId(order), "7"))), overview,
						with(expected, "amountLeftToPay", legalEntity ? "113" : "93"));
			}
			case DELETE_PAYMENT -> {
				OrderRecord order = order(legalEntity);
				yield new Response(ok(caller, put("/api/orders/deletePayment/" + order.getId())
						.param("paymentId", paymentId(order).toString())), overview,
						with(expected, "amountLeftToPay", legalEntity ? "120" : "100"));
			}
		};
	}

	private static Map<String, String> with(Map<String, String> values, String key, String value) {
		values.put(key, value);
		return values;
	}

	@ParameterizedTest
	@EnumSource(Endpoint.class)
	void aNonAdminResponseHasNoPriceValues(Endpoint endpoint) throws Exception {
		Response response = call(endpoint, nonAdmin(), true);

		assertThat(response.order()).isNotNull();
		for (String field : PRICE_FIELDS) {
			assertThat(response.order().hasNonNull(field)).as(field).isFalse();
		}
	}

	static Stream<Arguments> adminResponses() {
		return Stream.of(Endpoint.values()).flatMap(endpoint -> Stream.of("company_admin", "superadmin")
				.flatMap(kind -> Stream.of(true, false).map(legal -> Arguments.of(endpoint, kind, legal))));
	}

	@ParameterizedTest
	@MethodSource("adminResponses")
	void anAdminResponseKeepsThePriceValues(Endpoint endpoint, String kind, boolean legalEntity) throws Exception {
		Response response = call(endpoint, admin(kind), legalEntity);

		for (String field : response.priceFields()) {
			assertNumber(response.order(), field, response.expected().get(field));
		}
	}

	@ParameterizedTest
	@ValueSource(booleans = {true, false})
	void aNonAdminWithPaymentAddStillWorksWithPaymentsAndSeesWhatWasPaid(boolean legalEntity) throws Exception {
		User caller = user("custom-" + users, List.of("payment-add"));
		OrderRecord order = order(legalEntity);

		assertThat(ok(caller, get("/api/orders/payments/" + order.getId()))).hasSize(1);
		JsonNode added = ok(caller, body(post("/api/orders/addPayment/" + order.getId()), payment(null, "5")));
		assertNumber(added, "amountPaid", "35");
		assertThat(added.get("payments")).hasSize(2);
		JsonNode edited = ok(caller, body(put("/api/orders/editPayment/" + order.getId()),
				payment(paymentId(order), "7")));
		assertNumber(edited, "amountPaid", "12");
		assertThat(edited.get("payments")).hasSize(2);
		JsonNode deleted = ok(caller, put("/api/orders/deletePayment/" + order.getId())
				.param("paymentId", paymentId(order).toString()));
		assertNumber(deleted, "amountPaid", "5");
		assertThat(deleted.get("payments")).hasSize(1);
	}

	@ParameterizedTest
	@ValueSource(booleans = {true, false})
	void aNonAdminSavesANewNameWithoutAPriceAndEveryStoredAmountStaysTheSame(boolean legalEntity) throws Exception {
		OrderRecord order = order(legalEntity);
		Map<String, Object> before = amounts(order);

		ok(nonAdmin(), edit(order, "renamed", "40", ",\"legalEntity\":" + legalEntity));

		assertThat(column(order, "name")).isEqualTo("renamed");
		assertThat(amounts(order)).isEqualTo(before);
	}

	@ParameterizedTest
	@ValueSource(strings = {"999", "0", "null"})
	void aPriceSentByANonAdminIsIgnored(String price) throws Exception {
		OrderRecord order = order(false);
		Map<String, Object> before = amounts(order);

		ok(nonAdmin(), edit(order, "renamed", "40", ",\"salePrice\":" + price));

		assertThat(column(order, "name")).isEqualTo("renamed");
		assertThat(amounts(order)).isEqualTo(before);
	}

	@ParameterizedTest
	@ValueSource(strings = {"", ",\"salePrice\":999"})
	void aNonAdminChangingTheAcquisitionCostRecalculatesOnlyThePriceDifference(String priceProperty)
			throws Exception {
		OrderRecord order = order(true);
		Map<String, Object> before = amounts(order);

		ok(nonAdmin(), edit(order, "jersey", "55", priceProperty));

		Map<String, Object> after = amounts(order);
		assertAmount(after, "acquisition_cost", "55");
		assertAmount(after, "price_difference", "45");
		for (String column : List.of("sale_price", "sale_price_with_tax", "amount_paid", "amount_left_to_pay",
				"amount_left_to_pay_with_tax")) {
			assertThat(after.get(column)).as(column).isEqualTo(before.get(column));
		}
	}

	@ParameterizedTest
	@ValueSource(strings = {"company_admin", "superadmin"})
	void anAdminPriceChangeUpdatesEveryDerivedAmount(String kind) throws Exception {
		OrderRecord order = order(true);

		JsonNode dto = ok(admin(kind), edit(order, "jersey", "40", ",\"salePrice\":200,\"legalEntity\":true"));

		Map<String, Object> after = amounts(order);
		assertAmount(after, "sale_price", "200");
		assertAmount(after, "sale_price_with_tax", "240");
		assertAmount(after, "price_difference", "160");
		assertAmount(after, "amount_paid", "30");
		assertAmount(after, "amount_left_to_pay", "170");
		assertAmount(after, "amount_left_to_pay_with_tax", "210");
		assertNumber(dto, "amountLeftToPay", "210");
	}

	@ParameterizedTest
	@CsvSource(value = {"company_admin|''", "company_admin|,\"salePrice\":null", "superadmin|''",
			"superadmin|,\"salePrice\":null"}, delimiter = '|')
	void anAdminSavingWithoutAPriceGets400AndNothingChanges(String kind, String priceProperty) throws Exception {
		OrderRecord order = order(false);

		JsonNode problem = assertRefused(admin(kind), edit(order, "renamed", "55", priceProperty), 400);

		assertThat(problem.get("description").asText()).contains("salePrice");
	}

	@ParameterizedTest
	@ValueSource(strings = {"company_admin", "superadmin", "non-admin"})
	void creatingWithoutAPriceIs400(String kind) throws Exception {
		User caller = "non-admin".equals(kind) ? nonAdmin() : admin(kind);

		for (String price : List.of("", ",\"salePrice\":null")) {
			JsonNode problem = assertRefused(caller,
					body(post("/api/orders/create"), "{\"name\":\"new\",\"acquisitionCost\":5" + price + "}"), 400);

			assertThat(problem.get("description").asText()).contains("salePrice");
		}
	}

	@ParameterizedTest
	@CsvSource({"company_admin, true", "company_admin, false", "superadmin, true", "superadmin, false"})
	void theAmountLeftToPayUpdatesForAnAdminAfterAddEditAndDeletePayment(String kind, boolean legalEntity)
			throws Exception {
		User caller = admin(kind);
		OrderRecord order = order(legalEntity);
		BigDecimal price = new BigDecimal(legalEntity ? "120" : "100");

		JsonNode added = ok(caller, body(post("/api/orders/addPayment/" + order.getId()), payment(null, "5")));
		assertNumber(added, "amountLeftToPay", price.subtract(new BigDecimal("35")).toString());
		JsonNode edited = ok(caller, body(put("/api/orders/editPayment/" + order.getId()),
				payment(paymentId(order), "7")));
		assertNumber(edited, "amountLeftToPay", price.subtract(new BigDecimal("12")).toString());
		JsonNode deleted = ok(caller, put("/api/orders/deletePayment/" + order.getId())
				.param("paymentId", paymentId(order).toString()));
		assertNumber(deleted, "amountLeftToPay", price.subtract(new BigDecimal("5")).toString());
	}

	@ParameterizedTest
	@ValueSource(booleans = {true, false})
	void theTrackingPageStillReturnsTheAmountLeftToPay(boolean legalEntity) throws Exception {
		OrderRecord order = order(legalEntity);

		JsonNode tracked = json(mvc.perform(get("/api/orders/track/acme-price/" + order.getTrackingId()))
				.andExpect(status().isOk()));

		assertNumber(tracked, "amountLeftToPay", "70");
		assertNumber(tracked, "amountLeftToPayWithTax", "90");
	}

	private ObjectNode contactInfo() {
		ObjectNode contact = mapper.createObjectNode();
		contact.put("fullName", "Ana Anic");
		contact.put("phoneNumber", "+381 64 5550000");
		contact.put("address", "Knez Mihailova 1");
		contact.put("zipCode", "11000");
		contact.put("city", "Beograd");
		return contact;
	}

	private static MockHttpServletRequestBuilder combine(OrderRecord main, OrderRecord other, JsonNode contact) {
		String contactProperty = contact == null ? "" : ",\"contactInfo\":" + contact;
		return body(post("/api/orders/combineExtensions"), "{\"extensionIds\":[" + main.getId() + "," + other.getId()
				+ "],\"name\":\"combined\",\"description\":\"d\"" + contactProperty + "}");
	}

	@ParameterizedTest
	@ValueSource(booleans = {true, false})
	void aNonAdminWithEveryPrivilegeCannotCombine(boolean withContactInfo) throws Exception {
		assertRefused(nonAdmin(),
				combine(extensionRequest(), extensionRequest(), withContactInfo ? contactInfo() : null), 403);
	}

	@ParameterizedTest
	@ValueSource(strings = {"company_admin", "superadmin"})
	void anAdminCanCombine(String kind) throws Exception {
		OrderRecord main = extensionRequest();
		OrderRecord other = extensionRequest();

		ok(admin(kind), combine(main, other, contactInfo()));

		assertThat(column(main, "name")).isEqualTo("combined");
		assertThat(column(main, "full_name")).isEqualTo("Ana Anic");
		assertThat(column(other, "deleted")).isEqualToIgnoringCase("true");
	}

	@Test
	void aSuperadminWithoutASelectedCompanyCannotCombine() throws Exception {
		User superadmin = admin("superadmin");
		OrderRecord main = extensionRequest();
		OrderRecord other = extensionRequest();
		Map<String, List<Map<String, Object>>> before = snapshot();

		mvc.perform(combine(main, other, contactInfo()).header("Authorization",
				"Bearer " + jwtService.generateToken(Map.of("superadmin", true), superadmin)))
				.andExpect(status().isForbidden());

		assertThat(snapshot()).isEqualTo(before);
	}

	@ParameterizedTest
	@ValueSource(strings = {"company_admin", "non-admin"})
	void savingWithoutAnAcquisitionCostIsRefusedAndChangesNothing(String kind) throws Exception {
		User caller = "non-admin".equals(kind) ? nonAdmin() : admin(kind);

		assertRefused(caller, body(put("/api/orders/" + order(false).getId()),
				"{\"name\":\"edited\",\"salePrice\":100}"), 400);
	}

	@ParameterizedTest
	@ValueSource(strings = {"company_admin", "superadmin"})
	void combiningChecksThatContactDetailsArePresentAndNotTheirFormat(String kind) throws Exception {
		ObjectNode contact = contactInfo();
		CONTACT_FIELDS.forEach(field -> contact.put(field, "x"));

		ok(admin(kind), combine(extensionRequest(), extensionRequest(), contact));
	}

	static Stream<Arguments> incompleteContactDetails() {
		return Stream.of("company_admin", "superadmin").flatMap(kind -> Stream.concat(
				Stream.of(Arguments.of(kind, "contactInfo", "absent"), Arguments.of(kind, "contactInfo", "null")),
				CONTACT_FIELDS.stream().flatMap(field -> Stream.of("absent", "null", "empty", "blank")
						.map(problem -> Arguments.of(kind, field, problem)))));
	}

	@ParameterizedTest
	@MethodSource("incompleteContactDetails")
	void combiningWithoutARequiredContactDetailIs400AndChangesNothing(String kind, String field, String problem)
			throws Exception {
		JsonNode contact;
		if ("contactInfo".equals(field)) {
			contact = "absent".equals(problem) ? null : mapper.nullNode();
		} else {
			ObjectNode details = contactInfo();
			switch (problem) {
				case "absent" -> details.remove(field);
				case "null" -> details.putNull(field);
				case "empty" -> details.put(field, "");
				default -> details.put(field, "   ");
			}
			contact = details;
		}

		assertRefused(admin(kind), combine(extensionRequest(), extensionRequest(), contact), 400);
	}
}
