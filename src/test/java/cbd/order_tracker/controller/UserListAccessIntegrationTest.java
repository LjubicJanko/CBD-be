package cbd.order_tracker.controller;

import cbd.order_tracker.config.TenantContext;
import cbd.order_tracker.model.Privilege;
import cbd.order_tracker.model.Role;
import cbd.order_tracker.model.Tenant;
import cbd.order_tracker.model.User;
import cbd.order_tracker.model.enums.Feature;
import cbd.order_tracker.repository.PrivilegeRepository;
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

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UserListAccessIntegrationTest {

	private static final String USERS = "/api/profile/admin/allUsers";
	private static final String EMPLOYEES = "/api/attendance/employees";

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

	private final Map<String, Privilege> privileges = new HashMap<>();
	private Tenant acme;
	private User companyAdmin;
	private User superadmin;
	private int users;

	@BeforeEach
	void setup() {
		wipe();
		for (String name : List.of("order-create", "payment-add", "attendance-check-in", "attendance-view-all",
				"attendance-edit")) {
			privileges.put(name, privilegeRepository.save(new Privilege(name)));
		}
		acme = tenant("Acme", "acme-users");
		companyAdmin = user(acme, "company_admin", List.of());
		user(tenant("Other", "other-users"), "company_admin", List.of());
		superadmin = new User("Root", "root-users", "pw");
		superadmin.setSuperadmin(true);
		superadmin = userRepository.save(superadmin);
	}

	@AfterEach
	void cleanup() {
		TenantContext.clear();
		wipe();
	}

	private void wipe() {
		for (String table : List.of("users_roles", "users", "roles_privileges", "role", "privilege", "tenant")) {
			jdbc.update("DELETE FROM " + table);
		}
	}

	private Tenant tenant(String name, String slug) {
		Tenant tenant = new Tenant(name, slug);
		tenant.setActive(true);
		tenant.setFeatures(new HashSet<>(Set.of(Feature.ATTENDANCE.getKey())));
		return tenantRepository.save(tenant);
	}

	private User user(Tenant tenant, String roleName, List<String> names) {
		Role role = new Role(roleName);
		role.setPrivileges(new HashSet<>(names.stream().map(privileges::get).toList()));
		role = rolesRepository.save(role);
		String username = "user-list-" + users++;
		User user = new User("Name " + username, username, "pw");
		user.setTenant(tenant);
		user.setRoles(new HashSet<>(Set.of(role)));
		return userRepository.save(user);
	}

	private ResultActions call(User as, Tenant selected, String path) throws Exception {
		Map<String, Object> claims = new HashMap<>();
		claims.put("tenantId", as.getTenant() != null ? as.getTenant().getId() : null);
		claims.put("superadmin", as.isSuperadmin());
		MockHttpServletRequestBuilder request = get(path);
		if (selected != null) {
			request.header("X-Tenant-Id", selected.getId());
		}
		return mvc.perform(request.header("Authorization", "Bearer " + jwtService.generateToken(claims, as)));
	}

	private JsonNode json(ResultActions result) throws Exception {
		return mapper.readTree(result.andReturn().getResponse().getContentAsString());
	}

	private static Set<String> keys(JsonNode node) {
		Set<String> keys = new HashSet<>();
		for (Iterator<String> it = node.fieldNames(); it.hasNext(); ) {
			keys.add(it.next());
		}
		return keys;
	}

	private void assertRefused(User as, Tenant selected, String path) throws Exception {
		String body = call(as, selected, path).andExpect(status().isForbidden())
				.andReturn().getResponse().getContentAsString();

		assertThat(body).doesNotContain("user-list-");
	}

	@ParameterizedTest
	@CsvSource({"manager, false", "manager, true", "manufacturer, false", "manufacturer, true"})
	void userListReturns403ForStaff(String role, boolean manyPrivileges) throws Exception {
		User staff = user(acme, role, manyPrivileges ? List.copyOf(privileges.keySet()) : List.of());

		assertRefused(staff, null, USERS);
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void adminsReadTheUsersOfTheirCompany(boolean asSuperadmin) throws Exception {
		User manager = user(acme, "manager", List.of("order-create"));

		JsonNode body = json(call(asSuperadmin ? superadmin : companyAdmin, asSuperadmin ? acme : null, USERS)
				.andExpect(status().isOk()));

		assertThat(body).extracting(u -> u.get("username").asText())
				.containsExactlyInAnyOrder(companyAdmin.getUsername(), manager.getUsername());
		assertThat(body).allSatisfy(u -> assertThat(keys(u))
				.containsExactlyInAnyOrder("id", "fullName", "username", "createdAt", "roles", "superadmin"));
	}

	@Test
	void userListReturns403ForSuperadminWithoutASelectedCompany() throws Exception {
		assertRefused(superadmin, null, USERS);
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void employeeListHoldsOnlyIdAndNamesOfTheCompany(boolean asSuperadmin) throws Exception {
		User manager = user(acme, "manager", List.of("attendance-view-all", "attendance-check-in"));

		JsonNode body = json(call(asSuperadmin ? superadmin : manager, asSuperadmin ? acme : null, EMPLOYEES)
				.andExpect(status().isOk()));

		assertThat(body).extracting(u -> u.get("username").asText())
				.containsExactlyInAnyOrder(companyAdmin.getUsername(), manager.getUsername());
		assertThat(body).allSatisfy(u -> {
			assertThat(keys(u)).containsExactlyInAnyOrder("id", "fullName", "username");
			assertThat(u.get("fullName").asText()).isEqualTo("Name " + u.get("username").asText());
		});
		assertThat(body).extracting(u -> u.get("id").asInt())
				.containsExactlyInAnyOrder(companyAdmin.getId(), manager.getId());
	}

	@ParameterizedTest
	@ValueSource(strings = {"manager", "manufacturer"})
	void employeeListReturns403WithoutAttendanceViewAll(String role) throws Exception {
		User staff = user(acme, role, List.of("order-create", "payment-add", "attendance-check-in", "attendance-edit"));

		assertRefused(staff, null, EMPLOYEES);
	}

	@Test
	void employeeListReturns403WhenAttendanceIsOff() throws Exception {
		User manager = user(acme, "manager", List.of("attendance-view-all"));
		acme.setFeatures(new HashSet<>());
		tenantRepository.save(acme);

		assertRefused(manager, null, EMPLOYEES);
	}

	@Test
	void employeeListReturns403ForSuperadminWithoutASelectedCompany() throws Exception {
		assertRefused(superadmin, null, EMPLOYEES);
	}

	@Test
	void ownCompanyProfileIgnoresTheCompanySelectedByASuperadmin() throws Exception {
		superadmin.setRoles(new HashSet<>(companyAdmin.getRoles()));
		superadmin = userRepository.save(superadmin);

		assertRefused(superadmin, acme, "/api/profile/tenant");
		call(companyAdmin, null, "/api/profile/tenant").andExpect(status().isOk());
	}

	@Test
	void scanPageNeedsNoLoginWhileScanningDoes() throws Exception {
		mvc.perform(get("/api/attendance/scan/unknown-company/unknown-code")).andExpect(status().isNotFound());
		mvc.perform(post("/api/attendance/scan/unknown-code").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isForbidden());
	}
}
