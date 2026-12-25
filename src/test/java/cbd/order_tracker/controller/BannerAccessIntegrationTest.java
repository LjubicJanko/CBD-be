package cbd.order_tracker.controller;

import cbd.order_tracker.config.TenantContext;
import cbd.order_tracker.model.Banner;
import cbd.order_tracker.model.BannerPlacement;
import cbd.order_tracker.model.Privilege;
import cbd.order_tracker.model.Role;
import cbd.order_tracker.model.Tenant;
import cbd.order_tracker.model.User;
import cbd.order_tracker.model.dto.request.BannerReqDto;
import cbd.order_tracker.model.enums.Feature;
import cbd.order_tracker.model.enums.PageType;
import cbd.order_tracker.repository.BannerPlacementRepository;
import cbd.order_tracker.repository.BannerRepository;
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
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BannerAccessIntegrationTest {

	private static final List<String> MANY_PRIVILEGES = List.of("order-create", "order-info-edit", "order-cancel",
			"payment-add", "attendance-view-all", "attendance-edit", "location-manage");

	enum Action {
		CREATE, EDIT, DELETE, PUBLISH, UNPUBLISH, LIST;

		MockHttpServletRequestBuilder request(Long id) {
			return switch (this) {
				case CREATE -> body(post("/api/banners/create"), "{\"title\":\"created\",\"text\":\"t\"}");
				case EDIT -> body(put("/api/banners/edit/" + id), "{\"title\":\"edited\",\"text\":\"new text\"}");
				case DELETE -> delete("/api/banners/delete/" + id);
				case PUBLISH -> body(post("/api/banners/publish/" + id), "[\"HOME\",\"ORDER\"]");
				case UNPUBLISH -> post("/api/banners/unpublish/" + id);
				case LIST -> get("/api/banners/getAll");
			};
		}
	}

	enum Change {
		EDIT, DELETE, PUBLISH, UNPUBLISH;

		MockHttpServletRequestBuilder request(Long id) {
			return Action.valueOf(name()).request(id);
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
	private BannerRepository bannerRepository;
	@Autowired
	private BannerPlacementRepository placementRepository;

	private final Set<Privilege> privileges = new HashSet<>();
	private Tenant acme;
	private Tenant other;
	private Banner acmeLive;
	private Banner acmeDraft;
	private Banner otherLive;
	private User companyAdmin;
	private User superadmin;
	private int users;

	@BeforeEach
	void setup() {
		wipe();
		MANY_PRIVILEGES.forEach(name -> privileges.add(privilegeRepository.save(new Privilege(name))));
		acme = tenant("Acme", "acme-banner");
		other = tenant("Other", "other-banner");
		companyAdmin = user(acme, "company_admin", Set.of());
		superadmin = new User("Root", "root-banner", "pw");
		superadmin.setSuperadmin(true);
		superadmin = userRepository.save(superadmin);
		acmeLive = banner(acme, "acme live", PageType.HOME);
		acmeDraft = banner(acme, "acme draft");
		otherLive = banner(other, "other live", PageType.HOME);
	}

	@AfterEach
	void cleanup() {
		TenantContext.clear();
		wipe();
	}

	private void wipe() {
		for (String table : List.of("banner_placement", "banner", "users_roles", "users", "roles_privileges", "role",
				"privilege", "tenant")) {
			jdbc.update("DELETE FROM " + table);
		}
	}

	private Tenant tenant(String name, String slug) {
		Tenant tenant = new Tenant(name, slug);
		tenant.setActive(true);
		tenant.setFeatures(new HashSet<>(Set.of(Feature.BANNERS.getKey())));
		return tenantRepository.save(tenant);
	}

	private User user(Tenant tenant, String roleName, Set<Privilege> granted) {
		Role role = new Role(roleName);
		role.setPrivileges(new HashSet<>(granted));
		role = rolesRepository.save(role);
		String username = "user-banner-" + users++;
		User user = new User(username, username, "pw");
		user.setTenant(tenant);
		user.setRoles(new HashSet<>(Set.of(role)));
		return userRepository.save(user);
	}

	private Banner banner(Tenant tenant, String title, PageType... pages) {
		BannerReqDto dto = new BannerReqDto();
		dto.setTitle(title);
		dto.setText("text");
		Banner banner = new Banner(dto);
		banner.setTenant(tenant);
		banner = bannerRepository.save(banner);
		for (PageType page : pages) {
			placementRepository.save(BannerPlacement.builder().banner(banner).page(page).active(true).build());
		}
		return banner;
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

	private ResultActions call(User as, MockHttpServletRequestBuilder request) throws Exception {
		return call(as, as.isSuperadmin() ? acme : null, request);
	}

	private static MockHttpServletRequestBuilder body(MockHttpServletRequestBuilder request, String content) {
		return request.contentType(MediaType.APPLICATION_JSON).content(content);
	}

	private JsonNode json(ResultActions result) throws Exception {
		return mapper.readTree(result.andReturn().getResponse().getContentAsString());
	}

	private Map<String, List<Map<String, Object>>> snapshot() {
		Map<String, List<Map<String, Object>>> tables = new LinkedHashMap<>();
		for (String table : List.of("banner", "banner_placement")) {
			List<Map<String, Object>> rows = new ArrayList<>(jdbc.queryForList("SELECT * FROM " + table));
			rows.sort(Comparator.comparing(Object::toString));
			tables.put(table, rows);
		}
		return tables;
	}

	private void assertRefused(User as, Tenant selected, MockHttpServletRequestBuilder request, int expected)
			throws Exception {
		Map<String, List<Map<String, Object>>> before = snapshot();
		call(as, selected, request).andExpect(status().is(expected));
		assertThat(snapshot()).isEqualTo(before);
	}

	private List<String> activePages(Banner banner) {
		return jdbc.queryForList("SELECT page FROM banner_placement WHERE active = TRUE AND banner_id = ? ORDER BY page",
				String.class, banner.getId());
	}

	private String title(Banner banner) {
		return jdbc.queryForObject("SELECT title FROM banner WHERE id = ?", String.class, banner.getId());
	}

	private boolean deleted(Banner banner) {
		return jdbc.queryForObject("SELECT deleted FROM banner WHERE id = ?", Boolean.class, banner.getId());
	}

	private Long target(Action action) {
		return action == Action.PUBLISH ? acmeDraft.getId() : acmeLive.getId();
	}

	static Stream<Arguments> staffActions() {
		return Stream.of("manager", "manufacturer").flatMap(role -> Arrays.stream(Action.values())
				.flatMap(action -> Stream.of(Arguments.of(role, false, action), Arguments.of(role, true, action))));
	}

	@ParameterizedTest
	@MethodSource("staffActions")
	void returns403ForStaff(String role, boolean manyPrivileges, Action action) throws Exception {
		User staff = user(acme, role, manyPrivileges ? privileges : Set.of());

		assertRefused(staff, null, action.request(target(action)), 403);
	}

	@ParameterizedTest
	@EnumSource(Action.class)
	void companyAdminManagesOwnBanners(Action action) throws Exception {
		assertSucceeds(companyAdmin, action);
	}

	@ParameterizedTest
	@EnumSource(Action.class)
	void superadminManagesBannersOfTheSelectedCompany(Action action) throws Exception {
		assertSucceeds(superadmin, action);
	}

	private void assertSucceeds(User caller, Action action) throws Exception {
		ResultActions result = call(caller, action.request(target(action))).andExpect(status().isOk());

		switch (action) {
			case CREATE -> assertThat(jdbc.queryForObject("SELECT tenant_id FROM banner WHERE title = 'created'",
					Long.class)).isEqualTo(acme.getId());
			case EDIT -> {
				assertThat(title(acmeLive)).isEqualTo("edited");
				assertThat(json(result).get("text").asText()).isEqualTo("new text");
			}
			case DELETE -> assertThat(deleted(acmeLive)).isTrue();
			case PUBLISH -> {
				assertThat(activePages(acmeDraft)).containsExactly("HOME", "ORDER");
				assertThat(activePages(acmeLive)).isEmpty();
				assertThat(activePages(otherLive)).containsExactly("HOME");
			}
			case UNPUBLISH -> {
				assertThat(activePages(acmeLive)).isEmpty();
				assertThat(activePages(otherLive)).containsExactly("HOME");
			}
			case LIST -> assertThat(json(result)).extracting(b -> b.get("title").asText())
					.containsExactlyInAnyOrder("acme live", "acme draft");
		}
	}

	@ParameterizedTest
	@EnumSource(Action.class)
	void returns403ForSuperadminWithoutASelectedCompany(Action action) throws Exception {
		assertRefused(superadmin, null, action.request(target(action)), 403);
	}

	@ParameterizedTest
	@EnumSource(Change.class)
	void returns403ForCompanyAdminOnAnotherCompanysBanner(Change change) throws Exception {
		assertRefused(companyAdmin, null, change.request(otherLive.getId()), 403);
	}

	@ParameterizedTest
	@EnumSource(Change.class)
	void returns403ForSuperadminOnABannerOutsideTheSelectedCompany(Change change) throws Exception {
		assertRefused(superadmin, acme, change.request(otherLive.getId()), 403);
	}

	@ParameterizedTest
	@EnumSource(Change.class)
	void returns403ForABannerWithoutACompany(Change change) throws Exception {
		Banner orphan = banner(null, "orphan", PageType.ORDER);

		assertRefused(companyAdmin, null, change.request(orphan.getId()), 403);
		assertRefused(superadmin, acme, change.request(orphan.getId()), 403);
	}

	@ParameterizedTest
	@EnumSource(Change.class)
	void returns404ForAnUnknownBanner(Change change) throws Exception {
		assertRefused(companyAdmin, null, change.request(999999L), 404);
	}

	@ParameterizedTest
	@EnumSource(Change.class)
	void returns403ForAnUnknownBannerWithoutASelectedCompany(Change change) throws Exception {
		assertRefused(superadmin, null, change.request(999999L), 403);
	}

	@ParameterizedTest
	@EnumSource(Change.class)
	void returns404ForADeletedBanner(Change change) throws Exception {
		jdbc.update("UPDATE banner SET deleted = TRUE WHERE id = ?", acmeDraft.getId());

		assertRefused(companyAdmin, null, change.request(acmeDraft.getId()), 404);
	}

	@ParameterizedTest
	@EnumSource(Action.class)
	void returns403ForCompanyAdminWhenBannersAreOff(Action action) throws Exception {
		acme.setFeatures(new HashSet<>());
		tenantRepository.save(acme);

		assertRefused(companyAdmin, null, action.request(target(action)), 403);
	}

	@Test
	void publicActiveBannerNeedsNoLogin() throws Exception {
		JsonNode banner = json(mvc.perform(get("/api/banners/active/" + acme.getSlug())).andExpect(status().isOk()));

		assertThat(banner.get("title").asText()).isEqualTo("acme live");
		assertThat(banner.get("activePages")).extracting(JsonNode::asText).containsExactly("HOME");
	}

	@Test
	void publishedBannerStaysReadableByStaff() throws Exception {
		User staff = user(acme, "manufacturer", Set.of());

		JsonNode banner = json(call(staff, get("/api/banners/published")).andExpect(status().isOk()));

		assertThat(banner.get("title").asText()).isEqualTo("acme live");
	}
}
