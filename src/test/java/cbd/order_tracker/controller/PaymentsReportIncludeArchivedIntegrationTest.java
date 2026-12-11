package cbd.order_tracker.controller;

import cbd.order_tracker.config.TenantContext;
import cbd.order_tracker.model.OrderExecutionStatus;
import cbd.order_tracker.model.OrderRecord;
import cbd.order_tracker.model.Payment;
import cbd.order_tracker.model.PaymentMethod;
import cbd.order_tracker.model.Role;
import cbd.order_tracker.model.Tenant;
import cbd.order_tracker.model.User;
import cbd.order_tracker.model.dto.request.OrderRequestDto;
import cbd.order_tracker.model.enums.Feature;
import cbd.order_tracker.repository.OrderRepository;
import cbd.order_tracker.repository.PaymentRepository;
import cbd.order_tracker.repository.RolesRepository;
import cbd.order_tracker.repository.TenantRepository;
import cbd.order_tracker.repository.UserRepository;
import cbd.order_tracker.service.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Payments report with the optional {@code includeArchived} flag (archived orders' payments added on request,
 * canceled orders' payments never included), end to end: real security filter chain (JWT),
 * controller, service and the Spring Data payment-report queries on the in-memory test database.
 *
 * <p>Fixture (tenant A): Active (ACTIVE, 100.00 CASH, 2026-09-10), Paused (PAUSED, 50.00 ACCOUNT, 2026-09-11),
 * Archived (ARCHIVED, 30.00 INVOICE, 2026-09-12), Canceled (CANCELED, 20.00 CASH, 2026-09-13) and a soft-deleted
 * ARCHIVED order (999.00 CASH, 2026-09-14); tenant B has an ARCHIVED order with a 777.00 payment.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaymentsReportIncludeArchivedIntegrationTest {

	private static final String URL = "/api/reports/payments";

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
	private UserRepository userRepository;
	@Autowired
	private OrderRepository orderRepository;
	@Autowired
	private PaymentRepository paymentRepository;

	private Tenant tenantA;
	private Role adminRole;
	private User adminA;
	private User managerA;
	private User root;
	private OrderRecord archived;

	@BeforeEach
	void setup() {
		wipe();
		tenantA = tenant("Tenant A", "tenant-a-payments");
		Tenant tenantB = tenant("Tenant B", "tenant-b-payments");
		adminRole = rolesRepository.save(new Role("company_admin"));
		Role managerRole = rolesRepository.save(new Role("manager"));
		adminA = user("adminA", tenantA, adminRole);
		managerA = user("managerA", tenantA, managerRole);
		root = new User("Root", "root-payments", "pw");
		root.setSuperadmin(true);
		root = userRepository.save(root);

		payment(order("Active", OrderExecutionStatus.ACTIVE, false, tenantA), "100.00", PaymentMethod.CASH, "2026-09-10");
		payment(order("Paused", OrderExecutionStatus.PAUSED, false, tenantA), "50.00", PaymentMethod.ACCOUNT, "2026-09-11");
		archived = order("Archived", OrderExecutionStatus.ARCHIVED, false, tenantA);
		payment(archived, "30.00", PaymentMethod.INVOICE, "2026-09-12");
		payment(order("Canceled", OrderExecutionStatus.CANCELED, false, tenantA), "20.00", PaymentMethod.CASH, "2026-09-13");
		payment(order("Deleted", OrderExecutionStatus.ARCHIVED, true, tenantA), "999.00", PaymentMethod.CASH, "2026-09-14");
		payment(order("Other tenant", OrderExecutionStatus.ARCHIVED, false, tenantB), "777.00", PaymentMethod.CASH, "2026-09-10");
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
		t.setFeatures(new HashSet<>(Set.of(Feature.ORDERS.getKey(), Feature.REPORTS.getKey())));
		return tenantRepository.save(t);
	}

	private User user(String username, Tenant tenant, Role role) {
		User u = new User(username, username, "pw");
		u.setTenant(tenant);
		u.setRoles(new HashSet<>(Set.of(role)));
		return userRepository.save(u);
	}

	private OrderRecord order(String name, OrderExecutionStatus execution, boolean deleted, Tenant tenant) {
		OrderRequestDto dto = new OrderRequestDto();
		dto.setName(name);
		dto.setSalePrice(new BigDecimal("1000"));
		dto.setAcquisitionCost(new BigDecimal("40"));
		dto.setPlannedEndingDate(LocalDate.parse("2026-12-24"));
		OrderRecord r = new OrderRecord(dto);
		r.setTenant(tenant);
		r.setExecutionStatus(execution);
		r.setDeleted(deleted);
		return orderRepository.save(r);
	}

	private void payment(OrderRecord order, String amount, PaymentMethod method, String date) {
		Payment p = new Payment();
		p.setOrder(order);
		p.setPayer("Payer of " + order.getName());
		p.setAmount(new BigDecimal(amount));
		p.setPaymentMethod(method);
		p.setPaymentDate(LocalDate.parse(date));
		paymentRepository.save(p);
	}

	// ---------------------------------------------------------------- helpers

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

	private JsonNode report(User as, String query) throws Exception {
		return json(call(as, get(URL + query)).andExpect(status().isOk()));
	}

	private JsonNode report(String query) throws Exception {
		return report(adminA, query);
	}

	private static List<String> orderNames(JsonNode body) {
		List<String> names = new ArrayList<>();
		body.get("data").forEach(row -> names.add(row.get("orderName").asText()));
		return names;
	}

	private static JsonNode rowOf(JsonNode body, String orderName) {
		for (JsonNode row : body.get("data")) {
			if (orderName.equals(row.get("orderName").asText())) {
				return row;
			}
		}
		throw new AssertionError("no row for order " + orderName);
	}

	private static List<String> fieldNames(JsonNode node) {
		List<String> names = new ArrayList<>();
		for (Iterator<String> it = node.fieldNames(); it.hasNext(); ) {
			names.add(it.next());
		}
		return names;
	}

	private static void assertMoney(JsonNode value, String expected) {
		assertThat(value.decimalValue()).isEqualByComparingTo(expected);
	}

	private static void assertNoTotalIncludes(JsonNode body, String amount) {
		BigDecimal excluded = new BigDecimal(amount);
		assertThat(body.get("totals").get("overall").decimalValue()).isLessThan(excluded);
		assertThat(body.get("totals").get("bankTotal").decimalValue()).isLessThan(excluded);
		body.get("totals").get("byMethod").forEach(v -> assertThat(v.decimalValue()).isLessThan(excluded));
		body.get("data").forEach(row -> assertThat(row.get("amount").decimalValue()).isNotEqualByComparingTo(excluded));
	}

	// ---------------------------------------------------------------- scenarios

	@Test
	void withoutIncludeArchivedTheReportIsExactlyTodaysActiveAndPausedOrdersOnly() throws Exception {
		JsonNode body = report("");

		assertThat(orderNames(body)).containsExactlyInAnyOrder("Active", "Paused");
		assertThat(body.get("totalElements").asLong()).isEqualTo(2);
		assertMoney(body.get("totals").get("overall"), "150.00");
		assertThat(body.get("totals").get("count").asLong()).isEqualTo(2);
		assertMoney(body.get("totals").get("byMethod").get("CASH"), "100.00");
		assertMoney(body.get("totals").get("bankTotal"), "50.00");
	}

	@Test
	void includeArchivedFalseBehavesLikeTheParameterBeingAbsent() throws Exception {
		assertThat(report("?includeArchived=false")).isEqualTo(report(""));
	}

	@Test
	void includeArchivedTrueAddsPaymentsOfArchivedOrdersToRowsAndAllTotals() throws Exception {
		JsonNode body = report("?includeArchived=true");

		assertThat(orderNames(body)).containsExactlyInAnyOrder("Active", "Paused", "Archived");
		assertThat(body.get("totalElements").asLong()).isEqualTo(3);
		assertMoney(body.get("totals").get("overall"), "180.00");
		assertThat(body.get("totals").get("count").asLong()).isEqualTo(3);
		assertMoney(body.get("totals").get("byMethod").get("CASH"), "100.00");
		assertMoney(body.get("totals").get("byMethod").get("INVOICE"), "30.00");
		assertMoney(body.get("totals").get("bankTotal"), "80.00");
	}

	@Test
	void archivedOrdersPaymentsAreIncludedWhenIncludeArchivedIsTrue() throws Exception {
		JsonNode row = rowOf(report("?includeArchived=true"), "Archived");

		assertThat(row.get("orderExecutionStatus").asText()).isEqualTo("ARCHIVED");
	}

	@ParameterizedTest
	@ValueSource(strings = {"false", "true"})
	void canceledOrdersPaymentsAreExcludedInBothModes(String flag) throws Exception {
		JsonNode body = report("?includeArchived=" + flag);

		assertThat(orderNames(body)).doesNotContain("Canceled");
		body.get("data").forEach(row -> assertThat(row.get("orderExecutionStatus").asText()).isNotEqualTo("CANCELED"));
		assertMoney(body.get("totals").get("byMethod").get("CASH"), "100.00");
	}

	@ParameterizedTest
	@ValueSource(strings = {"false", "true"})
	void softDeletedOrdersPaymentsAreExcludedInBothModes(String flag) throws Exception {
		JsonNode body = report("?includeArchived=" + flag);

		assertThat(orderNames(body)).doesNotContain("Deleted");
		assertNoTotalIncludes(body, "999.00");
	}

	@ParameterizedTest
	@ValueSource(strings = {"false", "true"})
	void otherTenantsPaymentsAreExcludedInBothModes(String flag) throws Exception {
		JsonNode body = report("?includeArchived=" + flag);

		assertThat(orderNames(body)).doesNotContain("Other tenant");
		assertNoTotalIncludes(body, "777.00");
	}

	@Test
	void methodsFilterAppliesToRowsOverallAndCountWhileByMethodAndBankTotalIgnoreItWithArchivedOrdersIncluded()
			throws Exception {
		JsonNode body = report("?includeArchived=true&methods=CASH");

		assertThat(orderNames(body)).containsExactly("Active");
		assertMoney(body.get("totals").get("overall"), "100.00");
		assertThat(body.get("totals").get("count").asLong()).isEqualTo(1);
		assertMoney(body.get("totals").get("byMethod").get("INVOICE"), "30.00");
		assertMoney(body.get("totals").get("bankTotal"), "80.00");
	}

	@Test
	void dateRangePagingAndSortWorkTheSameWithIncludeArchivedTrue() throws Exception {
		JsonNode body = report("?includeArchived=true&from=2026-09-11&to=2026-09-13&perPage=1&page=1&sort=asc");

		assertThat(body.get("totalElements").asLong()).isEqualTo(2);
		assertThat(body.get("total").asInt()).isEqualTo(2);
		assertThat(orderNames(body)).containsExactly("Archived");
	}

	@Test
	void everyRowCarriesItsOrdersExecutionStatusAsTheLastField() throws Exception {
		JsonNode body = report("?includeArchived=true");

		body.get("data").forEach(row -> assertThat(fieldNames(row)).containsExactly("id", "orderId", "orderName",
				"trackingId", "payer", "amount", "paymentDate", "paymentMethod", "note", "orderExecutionStatus"));
		assertThat(rowOf(body, "Active").get("orderExecutionStatus").asText()).isEqualTo("ACTIVE");
		assertThat(rowOf(body, "Paused").get("orderExecutionStatus").asText()).isEqualTo("PAUSED");
	}

	@Test
	void anOrderRestoredFromArchiveIsLabeledAndCountedByItsCurrentStatus() throws Exception {
		archived.setExecutionStatus(OrderExecutionStatus.ACTIVE);
		orderRepository.save(archived);

		JsonNode body = report("");

		assertThat(rowOf(body, "Archived").get("orderExecutionStatus").asText()).isEqualTo("ACTIVE");
		assertThat(body.get("totalElements").asLong()).isEqualTo(3);
		assertMoney(body.get("totals").get("overall"), "180.00");
	}

	@Test
	void theOverviewsTotalAmountPaidKeepsCountingOnlyActiveAndPausedOrders() throws Exception {
		JsonNode body = json(call(adminA, get("/api/reports/orders")).andExpect(status().isOk()));

		assertMoney(body.get("totalAmountPaid"), "150.00");
	}

	@Test
	void aNonBooleanIncludeArchivedIsRejectedWith400() throws Exception {
		JsonNode body = json(call(adminA, get(URL + "?includeArchived=maybe")).andExpect(status().isBadRequest()));

		assertThat(body.get("detail").asText()).isEqualTo("Invalid value for parameter 'includeArchived'");
		assertThat(body.get("description").asText()).isEqualTo("Invalid value for parameter 'includeArchived'");
	}

	@Test
	void includeArchivedIsCaseInsensitive() throws Exception {
		assertThat(report("?includeArchived=TRUE")).isEqualTo(report("?includeArchived=true"));
	}

	@Test
	void anEmptyIncludeArchivedValueMeansTheDefaultFalse() throws Exception {
		assertThat(report("?includeArchived=")).isEqualTo(report(""));
	}

	@Test
	void aTenantWithOnlyArchivedAndCanceledOrderPaymentsSeesOnlyTheArchivedOnesAndOnlyWithIncludeArchivedTrue()
			throws Exception {
		Tenant tenantC = tenant("Tenant C", "tenant-c-payments");
		User adminC = user("adminC", tenantC, adminRole);
		payment(order("Archived only", OrderExecutionStatus.ARCHIVED, false, tenantC), "40.00", PaymentMethod.CASH,
				"2026-09-10");
		payment(order("Canceled only", OrderExecutionStatus.CANCELED, false, tenantC), "15.00", PaymentMethod.CASH,
				"2026-09-11");

		JsonNode defaultReport = report(adminC, "");
		assertThat(defaultReport.get("data")).isEmpty();
		assertMoney(defaultReport.get("totals").get("overall"), "0.00");
		assertThat(defaultReport.get("totals").get("count").asLong()).isZero();

		JsonNode withArchived = report(adminC, "?includeArchived=true");
		assertThat(orderNames(withArchived)).containsExactly("Archived only");
		assertThat(withArchived.get("totalElements").asLong()).isEqualTo(1);
		assertMoney(withArchived.get("totals").get("overall"), "40.00");
	}

	@Test
	void companyAdminsMayCallTheEndpoint() throws Exception {
		call(adminA, get(URL + "?includeArchived=true")).andExpect(status().isOk());
	}

	@Test
	void superadminsMayCallTheEndpoint() throws Exception {
		mvc.perform(get(URL + "?includeArchived=true")
						.header("Authorization", "Bearer " + token(root))
						.header("X-Tenant-Id", tenantA.getId().toString()))
				.andExpect(status().isOk());
	}

	@Test
	void managersAreForbidden() throws Exception {
		call(managerA, get(URL + "?includeArchived=true")).andExpect(status().isForbidden());
	}

	@Test
	void unauthenticatedCallersAreRejected() throws Exception {
		int withFlag = mvc.perform(get(URL + "?includeArchived=true")).andReturn().getResponse().getStatus();
		int withoutFlag = mvc.perform(get(URL)).andReturn().getResponse().getStatus();

		assertThat(withFlag).isIn(401, 403);
		assertThat(withFlag).isEqualTo(withoutFlag);
	}
}
