package cbd.order_tracker.controller;

import cbd.order_tracker.config.TenantContext;
import cbd.order_tracker.model.ContactInfo;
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
import cbd.order_tracker.repository.OrderRepository;
import cbd.order_tracker.repository.PrivilegeRepository;
import cbd.order_tracker.repository.RolesRepository;
import cbd.order_tracker.repository.TenantRepository;
import cbd.order_tracker.repository.UserRepository;
import cbd.order_tracker.service.JwtService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.jpa.properties.hibernate.session_factory.statement_inspector="
		+ "cbd.order_tracker.controller.OrderContactEditIntegrationTest$RecordedSql")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrderContactEditIntegrationTest {

	public static class RecordedSql implements StatementInspector {
		static final List<String> STATEMENTS = new CopyOnWriteArrayList<>();

		@Override
		public String inspect(String sql) {
			STATEMENTS.add(sql.toLowerCase());
			return sql;
		}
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

	private Tenant acme;
	private Tenant other;
	private User companyAdmin;
	private User superadmin;
	private int users;

	@BeforeEach
	void setup() {
		wipe();
		acme = tenant("Acme", "acme-contact");
		other = tenant("Other", "other-contact");
		companyAdmin = user(acme, "company_admin", Set.of());
		superadmin = new User("Root", "root-contact", "pw");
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

	private User user(Tenant tenant, String roleName, Set<Privilege> privileges) {
		Role role = new Role(roleName);
		role.setPrivileges(privileges);
		role = rolesRepository.save(role);
		String username = "user-contact-" + users++;
		User user = new User(username, username, "pw");
		user.setTenant(tenant);
		user.setRoles(new HashSet<>(Set.of(role)));
		return userRepository.save(user);
	}

	private OrderRecord order(Tenant tenant, OrderStatus stage, OrderExecutionStatus execution, boolean extension) {
		OrderRequestDto dto = new OrderRequestDto();
		dto.setName("jersey");
		dto.setDescription("blue");
		dto.setSalePrice(new BigDecimal("100"));
		dto.setAcquisitionCost(new BigDecimal("40"));
		dto.setPriority(OrderPriority.MEDIUM);
		dto.setPlannedEndingDate(LocalDate.now().plusDays(7));
		OrderRecord order = new OrderRecord(dto);
		order.setTenant(tenant);
		order.setStatus(stage);
		order.setExecutionStatus(execution);
		order.setExtension(extension);
		ContactInfo contactInfo = new ContactInfo();
		contactInfo.setFullName("Old Name");
		contactInfo.setPhoneNumber("111111");
		contactInfo.setAddress("Old 1");
		contactInfo.setZipCode("21000");
		contactInfo.setCity("Novi Sad");
		order.setContactInfo(contactInfo);
		return orderRepository.save(order);
	}

	private OrderRecord order(Tenant tenant) {
		return order(tenant, OrderStatus.SEWING, OrderExecutionStatus.ACTIVE, false);
	}

	private static Map<String, String> contact() {
		Map<String, String> contact = new LinkedHashMap<>();
		contact.put("fullName", "Ana Anic");
		contact.put("phoneNumber", "+381 60 123-456");
		contact.put("address", "Ulica 1");
		contact.put("zipCode", "11000");
		contact.put("city", "Beograd");
		return contact;
	}

	private MockHttpServletRequestBuilder edit(Long id, Map<String, String> contact) throws JsonProcessingException {
		return put("/api/orders/editContactInfo/" + id).contentType(MediaType.APPLICATION_JSON)
				.content(mapper.writeValueAsString(contact));
	}

	private ResultActions call(User as, Tenant selected, MockHttpServletRequestBuilder request) throws Exception {
		Map<String, Object> claims = new HashMap<>();
		claims.put("tenantId", as.getTenant() != null ? as.getTenant().getId() : null);
		claims.put("superadmin", as.isSuperadmin());
		if (selected != null) {
			request.header("X-Tenant-Id", selected.getId());
		}
		return mvc.perform(request.header("Authorization", "Bearer " + jwtService.generateToken(claims, as)));
	}

	private Map<String, List<Map<String, Object>>> snapshot() {
		Map<String, List<Map<String, Object>>> tables = new LinkedHashMap<>();
		for (String table : List.of("order_record", "payment", "order_status_history", "order_alias_ids",
				"notification")) {
			List<Map<String, Object>> rows = new ArrayList<>(jdbc.queryForList("SELECT * FROM " + table));
			rows.sort(Comparator.comparing(Object::toString));
			tables.put(table, rows);
		}
		return tables;
	}

	private Map<String, Object> row(OrderRecord order) {
		return jdbc.queryForMap("SELECT * FROM order_record WHERE id = ?", order.getId());
	}

	private void assertRefused(User as, Tenant selected, MockHttpServletRequestBuilder request, int expected)
			throws Exception {
		Map<String, List<Map<String, Object>>> before = snapshot();
		call(as, selected, request).andExpect(status().is(expected));
		assertThat(snapshot()).isEqualTo(before);
	}

	private void assertOnlyContactChanges(User as, Tenant selected, OrderRecord order) throws Exception {
		Map<String, Object> before = row(order);

		String response = call(as, selected, edit(order.getId(), contact())).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();

		JsonNode dto = mapper.readTree(response);
		assertThat(dto.get("id").asLong()).isEqualTo(order.getId());
		assertThat(dto.get("contactInfo")).isEqualTo(mapper.valueToTree(contact()));
		assertThat(dto.get("statusHistory")).hasSize(1);
		Map<String, Object> expected = new HashMap<>(before);
		expected.put("full_name", "Ana Anic");
		expected.put("phone_number", "+381 60 123-456");
		expected.put("address", "Ulica 1");
		expected.put("zip_code", "11000");
		expected.put("city", "Beograd");
		assertThat(row(order)).containsExactlyInAnyOrderEntriesOf(expected);
	}

	@ParameterizedTest
	@CsvSource({"DESIGN, ACTIVE, false", "DONE, ARCHIVED, false", "PENDING, PAUSED, true"})
	void companyAdminEditsContactDetailsAtAnyStage(OrderStatus stage, OrderExecutionStatus execution,
			boolean extension) throws Exception {
		assertOnlyContactChanges(companyAdmin, null, order(acme, stage, execution, extension));
	}

	@Test
	void superadminEditsContactDetailsForTheSelectedCompany() throws Exception {
		assertOnlyContactChanges(superadmin, acme,
				order(acme, OrderStatus.SHIPPED, OrderExecutionStatus.CANCELED, false));
	}

	@Test
	void requestWithoutALoginIsRefused() throws Exception {
		OrderRecord order = order(acme);
		Map<String, List<Map<String, Object>>> before = snapshot();

		mvc.perform(edit(order.getId(), contact())).andExpect(status().isForbidden());

		assertThat(snapshot()).isEqualTo(before);
	}

	@Test
	void userWhoIsNotAnAdminIsRefusedEvenWithOrderInfoEdit() throws Exception {
		User editor = user(acme, "editor", Set.of(privilegeRepository.save(new Privilege("order-info-edit"))));

		assertRefused(editor, null, edit(order(acme).getId(), contact()), 403);
	}

	@Test
	void superadminWithoutASelectedCompanyIsRefused() throws Exception {
		assertRefused(superadmin, null, edit(order(acme).getId(), contact()), 403);
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void orderOfAnotherCompanyIsRefused(boolean asSuperadmin) throws Exception {
		OrderRecord foreign = order(other);

		assertRefused(asSuperadmin ? superadmin : companyAdmin, asSuperadmin ? acme : null,
				edit(foreign.getId(), contact()), 403);
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void unknownOrDeletedOrderIsNotFound(boolean deleted) throws Exception {
		OrderRecord order = order(acme);
		order.setDeleted(true);
		orderRepository.save(order);

		assertRefused(companyAdmin, null, edit(deleted ? order.getId() : 999999L, contact()), 404);
	}

	@ParameterizedTest
	@CsvSource(nullValues = "missing", value = {
			"fullName, '  '",
			"phoneNumber, missing",
			"phoneNumber, not-a-phone",
			"zipCode, 123",
			"city, ''",
			"address, ' '"
	})
	void invalidContactDetailsAreRejected(String field, String value) throws Exception {
		Map<String, String> contact = contact();
		contact.put(field, value);

		assertRefused(companyAdmin, null, edit(order(acme).getId(), contact), 400);
	}

	@Test
	void orderIsReadWithAPessimisticWriteLock() throws Exception {
		OrderRecord order = order(acme);
		RecordedSql.STATEMENTS.clear();

		call(companyAdmin, null, edit(order.getId(), contact())).andExpect(status().isOk());

		assertThat(RecordedSql.STATEMENTS)
				.filteredOn(sql -> sql.startsWith("select") && sql.contains(" order_record "))
				.first().asString().contains("for update");
	}
}
