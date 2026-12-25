package cbd.order_tracker.controller;

import cbd.order_tracker.config.TenantContext;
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
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@AutoConfigureMockMvc
abstract class AbstractStageMoveIntegrationTest {

	private static final List<String> MOVE_PRIVILEGES = List.of("move-to-print-ready", "move-to-printing",
			"move-to-sewing", "move-to-ship-ready", "move-to-shipped", "move-to-done");

	@Autowired
	protected MockMvc mvc;
	@Autowired
	protected ObjectMapper mapper;
	@Autowired
	protected JdbcTemplate jdbc;
	@Autowired
	protected OrderRepository orderRepository;
	@Autowired
	private JwtService jwtService;
	@Autowired
	private TenantRepository tenantRepository;
	@Autowired
	private RolesRepository rolesRepository;
	@Autowired
	private PrivilegeRepository privilegeRepository;
	@Autowired
	private UserRepository userRepository;

	protected Tenant acme;
	protected Tenant other;
	protected User admin;
	protected User secondAdmin;
	protected User maker;
	protected User bystander;

	@BeforeEach
	void createCompany() {
		wipe();
		acme = tenant("Acme", "acme-stage");
		other = tenant("Other", "other-stage");
		Set<Privilege> moves = MOVE_PRIVILEGES.stream()
				.map(name -> privilegeRepository.save(new Privilege(name)))
				.collect(Collectors.toSet());
		admin = user("admin-stage", role("company_admin", moves));
		secondAdmin = user("second-admin-stage", role("company_admin", moves));
		maker = user("maker-stage", role("manufacturer", moves));
		bystander = user("bystander-stage", role("manager", Set.of()));
	}

	@AfterEach
	void removeCompany() {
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
		tenant.setFeatures(new HashSet<>(Set.of(Feature.ORDERS.getKey())));
		return tenantRepository.save(tenant);
	}

	private Role role(String name, Set<Privilege> privileges) {
		Role role = new Role(name);
		role.setPrivileges(new HashSet<>(privileges));
		return rolesRepository.save(role);
	}

	private User user(String username, Role role) {
		User user = new User(username, username, "pw");
		user.setTenant(acme);
		user.setRoles(new HashSet<>(Set.of(role)));
		return userRepository.save(user);
	}

	protected OrderRecord order(OrderStatus stage, Tenant tenant) {
		OrderRequestDto dto = new OrderRequestDto();
		dto.setName("jersey");
		dto.setDescription("blue");
		dto.setSalePrice(new BigDecimal("100"));
		dto.setAcquisitionCost(new BigDecimal("40"));
		dto.setPlannedEndingDate(LocalDate.now().plusDays(10));
		OrderRecord order = new OrderRecord(dto);
		order.setTenant(tenant);
		order.setStatus(stage);
		order.getStatusHistory().get(0).setStatus(stage);
		return orderRepository.save(order);
	}

	protected OrderRecord order(OrderStatus stage) {
		return order(stage, acme);
	}

	protected ResultActions call(User as, MockHttpServletRequestBuilder request) throws Exception {
		Map<String, Object> claims = new HashMap<>();
		claims.put("tenantId", as.getTenant().getId());
		claims.put("superadmin", false);
		return mvc.perform(request.header("Authorization", "Bearer " + jwtService.generateToken(claims, as)));
	}

	protected ResultActions move(User as, OrderRecord order, String body) throws Exception {
		return call(as, post("/api/orders/changeStatus/" + order.getId())
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	protected static String expecting(OrderStatus stage) {
		return "{\"expectedStatus\":\"" + stage + "\",\"closingComment\":\"finished\"}";
	}

	protected int statusOf(ResultActions result) {
		return result.andReturn().getResponse().getStatus();
	}

	protected JsonNode json(ResultActions result) throws Exception {
		return mapper.readTree(result.andReturn().getResponse().getContentAsString());
	}

	protected String column(OrderRecord order, String column) {
		return jdbc.queryForObject("SELECT " + column + " FROM order_record WHERE id = ?", String.class, order.getId());
	}

	protected void assertMovedOnceFromPrintingToSewing(OrderRecord order) {
		assertThat(column(order, "status")).isEqualTo("SEWING");
		assertThat(jdbc.queryForList("SELECT status FROM order_status_history WHERE order_id = ? ORDER BY id",
				String.class, order.getId())).containsExactly("PRINTING", "SEWING");
		assertThat(jdbc.queryForList("SELECT user_id FROM notification WHERE order_id = ?", Integer.class, order.getId()))
				.containsExactlyInAnyOrder(secondAdmin.getId(), maker.getId());
	}

	protected Map<String, List<Map<String, Object>>> snapshot() {
		Map<String, List<Map<String, Object>>> tables = new LinkedHashMap<>();
		for (String table : List.of("order_record", "order_status_history", "notification")) {
			List<Map<String, Object>> rows = new ArrayList<>(jdbc.queryForList("SELECT * FROM " + table));
			rows.sort(Comparator.comparing(Object::toString));
			tables.put(table, rows);
		}
		return tables;
	}
}
