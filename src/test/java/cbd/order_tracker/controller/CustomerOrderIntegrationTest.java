package cbd.order_tracker.controller;

import cbd.order_tracker.model.ContactInfo;
import cbd.order_tracker.model.OrderExecutionStatus;
import cbd.order_tracker.model.OrderRecord;
import cbd.order_tracker.model.OrderStatus;
import cbd.order_tracker.model.Privilege;
import cbd.order_tracker.model.Role;
import cbd.order_tracker.model.Tenant;
import cbd.order_tracker.model.User;
import cbd.order_tracker.model.dto.request.CreateTenantReqDto;
import cbd.order_tracker.model.dto.request.OrderExtensionReqDto;
import cbd.order_tracker.model.enums.Feature;
import cbd.order_tracker.repository.OrderRepository;
import cbd.order_tracker.repository.PrivilegeRepository;
import cbd.order_tracker.repository.RolesRepository;
import cbd.order_tracker.repository.TenantRepository;
import cbd.order_tracker.repository.UserRepository;
import cbd.order_tracker.service.JwtService;
import cbd.order_tracker.service.PlatformService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CustomerOrderIntegrationTest {

	private static final ObjectMapper JSON = new ObjectMapper();
	private static final String CREATE_URL = "/api/public/custom-orders/acme-custom";
	private static final byte[] PNG = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3};
	private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 4, 5};
	private static final byte[] WEBP = {'R', 'I', 'F', 'F', 1, 0, 0, 0, 'W', 'E', 'B', 'P', 9};

	@Autowired
	private MockMvc mvc;
	@Autowired
	private ObjectMapper mapper;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private JwtService jwtService;
	@Autowired
	private PlatformService platformService;
	@Autowired
	private TenantRepository tenantRepository;
	@Autowired
	private OrderRepository orderRepository;
	@Autowired
	private RolesRepository rolesRepository;
	@Autowired
	private PrivilegeRepository privilegeRepository;
	@Autowired
	private UserRepository userRepository;

	private Tenant acme;
	private User admin;
	private User mutedAdmin;
	private User mover;

	@BeforeEach
	void setup() {
		wipe();
		acme = tenant("Acme", "acme-custom", Feature.CUSTOM_ORDER, Feature.ORDERS);
		Role adminRole = rolesRepository.save(new Role("company_admin"));
		Role moverRole = new Role("designer");
		moverRole.setPrivileges(new HashSet<>(Set.of(
				privilegeRepository.save(new Privilege("move-to-print-ready")),
				privilegeRepository.save(new Privilege("order-cancel")))));
		moverRole = rolesRepository.save(moverRole);
		admin = user("admin-custom", acme, adminRole);
		mutedAdmin = user("muted-custom", acme, adminRole);
		mover = user("mover-custom", acme, moverRole);
	}

	@AfterEach
	void wipe() {
		for (String table : List.of("custom_order_file", "custom_order_line", "custom_order_design", "custom_order",
				"notification", "notification_preference", "order_status_history_related_names",
				"order_status_history", "order_alias_ids", "payment", "order_record", "users_roles", "users",
				"roles_privileges", "role", "privilege", "tenant")) {
			jdbc.update("DELETE FROM " + table);
		}
	}

	private Tenant tenant(String name, String slug, Feature... features) {
		Tenant tenant = new Tenant(name, slug);
		tenant.setFeatures(new HashSet<>(Arrays.stream(features).map(Feature::getKey).toList()));
		return tenantRepository.save(tenant);
	}

	private void setFeatures(Feature... features) {
		acme.setFeatures(new HashSet<>(Arrays.stream(features).map(Feature::getKey).toList()));
		acme = tenantRepository.save(acme);
	}

	private User user(String username, Tenant tenant, Role role) {
		User user = new User(username, username, "pw");
		user.setTenant(tenant);
		user.setRoles(new HashSet<>(Set.of(role)));
		return userRepository.save(user);
	}

	private static ObjectNode map(Object... entries) {
		ObjectNode map = JSON.createObjectNode();
		for (int i = 0; i < entries.length; i += 2) {
			set(map, (String) entries[i], entries[i + 1]);
		}
		return map;
	}

	private static void set(ObjectNode node, String field, Object value) {
		node.set(field, JSON.valueToTree(value));
	}

	private static ArrayNode list(Object... values) {
		return JSON.valueToTree(Arrays.asList(values));
	}

	private static ObjectNode line(String size, int quantity) {
		return map("size", size, "quantity", quantity);
	}

	private static ObjectNode design(String variant, String kitRole, Object... lines) {
		return map("variant", variant, "kitRole", kitRole, "templateKey", "stripes-1", "templateName", "Stripes",
				"lines", list(lines));
	}

	private static ObjectNode contact() {
		return map("fullName", "Ana Anic", "phoneNumber", "+381 60 123-456", "address", "Ulica 1",
				"zipCode", "11000", "city", "Beograd");
	}

	private static ObjectNode templateOrder() {
		return map("name", "FC Test", "sport", "FOOTBALL", "itemType", "FULL_KIT", "designType", "TEMPLATE",
				"printTeamName", false, "contactInfo", contact(),
				"designs", list(design("HOME", "PLAYER", line("M", 10), line("L", 8))));
	}

	private static ObjectNode customOrder() {
		ObjectNode order = templateOrder();
		order.put("designType", "CUSTOM");
		order.put("designBrief", "Blue with a white sash");
		ObjectNode design = design("HOME", "PLAYER", line("M", 5));
		design.remove("templateKey");
		design.remove("templateName");
		order.set("designs", list(design));
		return order;
	}

	private static ObjectNode firstDesign(ObjectNode order) {
		return order.withObject("/designs/0");
	}

	private static ObjectNode firstLine(ObjectNode order) {
		return order.withObject("/designs/0/lines/0");
	}

	private static MockMultipartFile file(String part, byte[] bytes) {
		return new MockMultipartFile(part, part + ".png", "image/png", bytes);
	}

	private ResultActions submit(Object order, MockMultipartFile... files) throws Exception {
		return submitTo(CREATE_URL, order, files);
	}

	private ResultActions submitTo(String url, Object order, MockMultipartFile... files) throws Exception {
		var request = multipart(url)
				.file(new MockMultipartFile("order", "", "application/json", mapper.writeValueAsBytes(order)));
		for (MockMultipartFile file : files) {
			request.file(file);
		}
		return mvc.perform(request);
	}

	private JsonNode json(ResultActions result) throws Exception {
		return mapper.readTree(result.andReturn().getResponse().getContentAsString());
	}

	private String create(Object order, MockMultipartFile... files) throws Exception {
		return json(submit(order, files).andExpect(status().isOk())).get("trackingId").asText();
	}

	private JsonNode track(String trackingId) throws Exception {
		return json(mvc.perform(get("/api/orders/track/acme-custom/" + trackingId)).andExpect(status().isOk()));
	}

	private long idOf(String trackingId) {
		return jdbc.queryForObject("SELECT id FROM order_record WHERE tracking_id = ?", Long.class, trackingId);
	}

	private Map<String, Object> row(String trackingId) {
		return jdbc.queryForMap("SELECT * FROM order_record WHERE tracking_id = ?", trackingId);
	}

	private Map<String, List<Map<String, Object>>> snapshot() {
		Map<String, List<Map<String, Object>>> tables = new LinkedHashMap<>();
		for (String table : List.of("order_record", "order_status_history", "custom_order", "custom_order_design",
				"custom_order_line", "notification")) {
			List<Map<String, Object>> rows = new ArrayList<>(jdbc.queryForList("SELECT * FROM " + table));
			rows.sort(Comparator.comparing(Object::toString));
			tables.put(table, rows);
		}
		return tables;
	}

	private void assertNothingSaved() {
		assertThat(snapshot().values()).allSatisfy(rows -> assertThat(rows).isEmpty());
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM custom_order_file", Long.class)).isZero();
	}

	private MockHttpServletRequestBuilder as(User user, MockHttpServletRequestBuilder request) {
		String token = jwtService.generateToken(
				new HashMap<>(Map.of("tenantId", user.getTenant().getId(), "superadmin", false)), user);
		return request.header("Authorization", "Bearer " + token);
	}

	private ResultActions changeStatus(User user, long orderId, String expectedStatus) throws Exception {
		return mvc.perform(as(user, post("/api/orders/changeStatus/" + orderId))
				.contentType(MediaType.APPLICATION_JSON).content("{\"expectedStatus\":\"" + expectedStatus + "\"}"));
	}

	private void setExecutionStatus(long orderId, OrderExecutionStatus executionStatus) throws Exception {
		mvc.perform(as(admin, put("/api/orders/changeExecutionStatus/" + orderId))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"executionStatus\":\"" + executionStatus + "\"}"))
				.andExpect(status().isOk());
	}

	private static ObjectNode editOf(ObjectNode order) {
		ObjectNode edit = map("name", "FC Renamed", "printTeamName", true, "contactInfo",
				map("fullName", "Mika Mikic", "phoneNumber", "0641234567", "address", "Nova 2", "zipCode", "21000",
						"city", "Novi Sad"),
				"designs", list(map("variant", "HOME", "kitRole", "PLAYER", "lines", list(line("XL", 3)))));
		if ("CUSTOM".equals(order.get("designType").asText())) {
			edit.put("designBrief", "Red instead");
		}
		return edit;
	}

	private ResultActions edit(String trackingId, Object body) throws Exception {
		return mvc.perform(put(CREATE_URL + "/" + trackingId).contentType(MediaType.APPLICATION_JSON)
				.content(mapper.writeValueAsString(body)));
	}

	private void assertEditRefused(String trackingId, Object body, int expected) throws Exception {
		Map<String, List<Map<String, Object>>> before = snapshot();
		edit(trackingId, body).andExpect(status().is(expected));
		assertThat(snapshot()).isEqualTo(before);
	}

	private OrderRecord extensionRequest() {
		OrderExtensionReqDto dto = new OrderExtensionReqDto();
		dto.setName("jersey");
		dto.setDescription("blue");
		ContactInfo contactInfo = mapper.convertValue(contact(), ContactInfo.class);
		dto.setContactInfo(contactInfo);
		OrderRecord order = new OrderRecord(dto);
		order.setTenant(acme);
		return orderRepository.save(order);
	}

	@Test
	void customOrderFeatureIsOptInPublicAndItsKeyIsAReservedSlug() throws Exception {
		CreateTenantReqDto dto = mapper.convertValue(map("name", "Fresh", "slug", "fresh-club"), CreateTenantReqDto.class);
		assertThat(platformService.createTenant(dto).getFeatures()).doesNotContain("custom-order");

		assertThat(json(mvc.perform(get("/api/public/tenants/acme-custom")).andExpect(status().isOk()))
				.get("features").toString()).contains("custom-order");

		CreateTenantReqDto reserved = mapper.convertValue(map("name", "X", "slug", "Custom-Order"), CreateTenantReqDto.class);
		assertThatThrownBy(() -> platformService.createTenant(reserved)).isInstanceOf(IllegalArgumentException.class);
	}

	private List<String> publicFeatures() throws Exception {
		return mapper.convertValue(json(mvc.perform(get("/api/public/tenants/acme-custom")).andExpect(status().isOk()))
				.get("features"), new TypeReference<List<String>>() {
		});
	}

	@Test
	void customOrderIsPublicOnlyWhileOrdersIsAlsoEnabledAndOrdersItselfStaysPrivate() throws Exception {
		setFeatures(Feature.CUSTOM_ORDER, Feature.ORDERS, Feature.BANNERS);
		assertThat(publicFeatures()).containsExactlyInAnyOrder("custom-order", "banners");

		setFeatures(Feature.CUSTOM_ORDER, Feature.BANNERS);
		assertThat(publicFeatures()).containsExactly("banners");
	}

	@Test
	void aCustomerCreatesAPendingOrder() throws Exception {
		String trackingId = create(templateOrder());

		assertThat(trackingId).hasSize(8);
		assertThat(row(trackingId))
				.containsEntry("status", "PENDING")
				.containsEntry("execution_status", "ACTIVE")
				.containsEntry("priority", "MEDIUM")
				.containsEntry("extension", false)
				.containsEntry("customer_order", true);
		assertThat(jdbc.queryForObject("SELECT sale_price + sale_price_with_tax + acquisition_cost + amount_paid"
				+ " + amount_left_to_pay + amount_left_to_pay_with_tax FROM order_record", java.math.BigDecimal.class))
				.isZero();
		assertThat(jdbc.queryForList("SELECT status FROM order_status_history", String.class)).containsExactly("PENDING");
	}

	@Test
	void nameIsKeptAndTheDescriptionIsGeneratedFromTheOrder() throws Exception {
		String trackingId = create(templateOrder());

		assertThat(row(trackingId))
				.containsEntry("name", "FC Test")
				.containsEntry("description", "Football full kit, template design, 18 pieces");
	}

	@ParameterizedTest
	@CsvSource({"FOOTBALL, FULL_KIT", "BASKETBALL, JERSEY"})
	void sportAndItemTypeAreStored(String sport, String itemType) throws Exception {
		ObjectNode order = templateOrder();
		order.put("sport", sport);
		order.put("itemType", itemType);

		JsonNode stored = track(create(order)).get("customOrder");

		assertThat(stored.get("sport").asText()).isEqualTo(sport);
		assertThat(stored.get("itemType").asText()).isEqualTo(itemType);
	}

	@ParameterizedTest
	@ValueSource(strings = {"TEMPLATE", "CUSTOM"})
	void oneDesignTypeAppliesToTheWholeOrder(String designType) throws Exception {
		String trackingId = create(designType.equals("TEMPLATE") ? templateOrder() : customOrder());

		assertThat(track(trackingId).get("customOrder").get("designType").asText()).isEqualTo(designType);
	}

	@Test
	void footballHomeAndAwayWithGoalkeepersAreStoredAndTheDatabaseRefusesADuplicatePair() throws Exception {
		ObjectNode order = templateOrder();
		order.set("designs", list(design("HOME", "PLAYER", line("M", 1)), design("HOME", "GOALKEEPER", line("L", 1)),
				design("AWAY", "PLAYER", line("S", 1)), design("AWAY", "GOALKEEPER", line("XL", 1))));

		JsonNode designs = track(create(order)).get("customOrder").get("designs");

		assertThat(designs).hasSize(4);
		assertThatThrownBy(() -> jdbc.update("INSERT INTO custom_order_design (custom_order_id, variant, kit_role)"
				+ " SELECT id, 'HOME', 'PLAYER' FROM custom_order"))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void basketballHomeAndAwayAreStored() throws Exception {
		ObjectNode order = templateOrder();
		order.put("sport", "BASKETBALL");
		order.set("designs", list(design("HOME", "PLAYER", line("M", 1)), design("AWAY", "PLAYER", line("S", 1))));

		assertThat(track(create(order)).get("customOrder").get("designs")).hasSize(2);
	}

	@Test
	void templateOrderStoresTheTemplateOfEachDesignAndNoColors() throws Exception {
		ObjectNode order = templateOrder();
		ObjectNode away = design("AWAY", "PLAYER", line("S", 1));
		away.put("templateKey", "hoops-2");
		away.put("templateName", "Hoops");
		order.set("designs", list(design("HOME", "PLAYER", line("M", 1)), away));

		JsonNode designs = track(create(order)).get("customOrder").get("designs");

		assertThat(designs.get(0).get("templateKey").asText()).isEqualTo("stripes-1");
		assertThat(designs.get(0).get("templateName").asText()).isEqualTo("Stripes");
		assertThat(designs.get(1).get("templateKey").asText()).isEqualTo("hoops-2");
		assertThat(designs.get(1).get("templateName").asText()).isEqualTo("Hoops");
		assertThat(designs.toString()).doesNotContainIgnoringCase("color");
	}

	@Test
	void customOrderStoresTheBriefAndTheReference() throws Exception {
		String trackingId = create(customOrder(), file("reference", JPEG));

		JsonNode stored = track(trackingId).get("customOrder");
		assertThat(stored.get("designBrief").asText()).isEqualTo("Blue with a white sash");
		assertThat(stored.get("hasReference").asBoolean()).isTrue();
		assertThat(stored.get("hasLogo").asBoolean()).isFalse();
		assertThat(jdbc.queryForObject("SELECT bytes FROM custom_order_file WHERE kind = 'REFERENCE'", byte[].class))
				.isEqualTo(JPEG);
	}

	@Test
	void sizeLinesAreStoredAsSent() throws Exception {
		Object[] lines = List.of("XS", "S", "M", "L", "XL", "XXL", "XXXL").stream()
				.map(size -> line(size, 2)).toArray();
		ObjectNode order = templateOrder();
		ObjectNode zero = line("M", 1);
		zero.put("number", "0");
		ObjectNode doubleZero = line("M", 1);
		doubleZero.put("number", "00");
		ObjectNode repeated = line("L", 1);
		repeated.put("number", "0");
		repeated.put("playerName", "Jovic");
		ArrayNode all = list(lines);
		all.add(zero).add(doubleZero).add(repeated);
		firstDesign(order).set("lines", all);

		JsonNode stored = track(create(order)).get("customOrder").get("designs").get(0).get("lines");

		assertThat(stored).extracting(line -> line.get("size").asText() + "/" + line.get("quantity").asInt() + "/"
						+ line.get("playerName").asText() + "/" + line.get("number").asText())
				.containsExactly("XS/2/null/null", "S/2/null/null", "M/2/null/null", "L/2/null/null", "XL/2/null/null",
						"XXL/2/null/null", "XXXL/2/null/null", "M/1/null/0", "M/1/null/00", "L/1/Jovic/0");
	}

	@Test
	void namesAreOptionalAndTheTeamNameCanGoOnAllShirts() throws Exception {
		ObjectNode order = templateOrder();
		order.put("printTeamName", true);

		assertThat(track(create(order)).get("customOrder").get("printTeamName").asBoolean()).isTrue();
	}

	@Test
	void logoIsOptionalAndSingle() throws Exception {
		assertThat(track(create(templateOrder(), file("logo", PNG))).get("customOrder").get("hasLogo").asBoolean())
				.isTrue();
		assertThat(track(create(templateOrder())).get("customOrder").get("hasLogo").asBoolean()).isFalse();
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM custom_order_file", Long.class)).isEqualTo(1);
	}

	@Test
	void invalidPhoneNumberIsRejected() throws Exception {
		ObjectNode order = templateOrder();
		ObjectNode contact = contact();
		contact.put("phoneNumber", "call me");
		order.set("contactInfo", contact);

		submit(order).andExpect(status().isBadRequest());

		assertNothingSaved();
	}

	@Test
	void trackingShowsTheItemsWithoutFileBytes() throws Exception {
		JsonNode tracked = track(create(templateOrder(), file("logo", PNG)));

		assertThat(tracked.get("customerOrder").asBoolean()).isTrue();
		assertThat(tracked.get("executionStatus").asText()).isEqualTo("ACTIVE");
		assertThat(tracked.get("customOrder").get("hasLogo").asBoolean()).isTrue();
		assertThat(tracked.toString()).doesNotContain("bytes");
		List<String> keys = new ArrayList<>();
		tracked.get("customOrder").fieldNames().forEachRemaining(keys::add);
		assertThat(keys).containsExactlyInAnyOrder("sport", "itemType", "designType", "designBrief", "printTeamName",
				"designs", "hasLogo", "hasReference");
	}

	@Test
	void trackingWorksWithCustomOrderAlone() throws Exception {
		setFeatures(Feature.CUSTOM_ORDER, Feature.ORDERS);

		assertThat(track(create(templateOrder())).get("name").asText()).isEqualTo("FC Test");
	}

	@ParameterizedTest
	@CsvSource({"PENDING, ACTIVE, true", "PENDING, PAUSED, true", "PENDING, CANCELED, false", "DESIGN, ACTIVE, false",
			"PENDING, ARCHIVED, false"})
	void editableFlag(OrderStatus stage, OrderExecutionStatus execution, boolean editable) throws Exception {
		String trackingId = create(templateOrder());
		jdbc.update("UPDATE order_record SET status = ?, execution_status = ?", stage.name(), execution.name());

		JsonNode tracked = track(trackingId);

		assertThat(tracked.get("editable").asBoolean()).isEqualTo(editable);
		assertThat(tracked.get("executionStatus").asText()).isEqualTo(execution.name());
	}

	@Test
	void aPendingOrderIsNotEditableOnceTheFeatureIsOff() throws Exception {
		String trackingId = create(templateOrder());
		setFeatures(Feature.ORDER_EXTENSION, Feature.ORDERS);

		assertThat(track(trackingId).get("editable").asBoolean()).isFalse();
	}

	@Test
	void trackingAnExtensionRequestStillHidesItsExecutionStatus() throws Exception {
		JsonNode tracked = track(extensionRequest().getTrackingId());

		assertThat(tracked.get("customerOrder").asBoolean()).isFalse();
		assertThat(tracked.get("customOrder").isNull()).isTrue();
		assertThat(tracked.get("executionStatus").isNull()).isTrue();
	}

	@Test
	void anExtensionRequestIsNotEditableWithoutTheOrderExtensionFeature() throws Exception {
		OrderRecord request = extensionRequest();

		assertThat(track(request.getTrackingId()).get("editable").asBoolean()).isFalse();

		setFeatures(Feature.CUSTOM_ORDER, Feature.ORDERS, Feature.ORDER_EXTENSION);
		assertThat(track(request.getTrackingId()).get("editable").asBoolean()).isTrue();
	}

	@Test
	void customerEditsAPendingOrderAndTheDescriptionIsRegenerated() throws Exception {
		ObjectNode order = templateOrder();
		String trackingId = create(order, file("logo", PNG));

		JsonNode saved = json(edit(trackingId, editOf(order)).andExpect(status().isOk()));

		assertThat(saved.get("name").asText()).isEqualTo("FC Renamed");
		assertThat(saved.get("description").asText()).isEqualTo("Football full kit, template design, 3 pieces");
		assertThat(saved.get("contactInfo").get("fullName").asText()).isEqualTo("Mika Mikic");
		assertThat(saved.get("editable").asBoolean()).isTrue();
		JsonNode custom = saved.get("customOrder");
		assertThat(custom.get("printTeamName").asBoolean()).isTrue();
		assertThat(custom.get("sport").asText()).isEqualTo("FOOTBALL");
		assertThat(custom.get("itemType").asText()).isEqualTo("FULL_KIT");
		assertThat(custom.get("designType").asText()).isEqualTo("TEMPLATE");
		assertThat(custom.get("designs").get(0).get("templateKey").asText()).isEqualTo("stripes-1");
		assertThat(custom.get("designs").get(0).get("lines")).hasSize(1);
		assertThat(custom.get("designs").get(0).get("lines").get(0).get("size").asText()).isEqualTo("XL");
		assertThat(custom.get("hasLogo").asBoolean()).isTrue();
		assertThat(track(trackingId)).isEqualTo(saved);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM custom_order_line", Long.class)).isEqualTo(1);
	}

	@Test
	void customerEditsTheDesignBriefOfACustomOrder() throws Exception {
		ObjectNode order = customOrder();
		String trackingId = create(order);

		edit(trackingId, editOf(order)).andExpect(status().isOk());

		assertThat(track(trackingId).get("customOrder").get("designBrief").asText()).isEqualTo("Red instead");
	}

	@ParameterizedTest
	@ValueSource(strings = {"edit", "editContactInfo"})
	void extensionEditEndpointsRejectCustomerOrders(String endpoint) throws Exception {
		setFeatures(Feature.CUSTOM_ORDER, Feature.ORDERS, Feature.ORDER_EXTENSION);
		String trackingId = create(templateOrder());
		Object body = endpoint.equals("edit")
				? map("name", "x", "description", "y", "contactInfo", contact())
				: contact();
		Map<String, List<Map<String, Object>>> before = snapshot();

		mvc.perform(put("/api/orderExtend/acme-custom/" + endpoint + "/" + trackingId)
						.contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body)))
				.andExpect(status().isConflict());

		assertThat(snapshot()).isEqualTo(before);
	}

	@Test
	void adminApprovesIntoDesign() throws Exception {
		long id = idOf(create(templateOrder()));

		JsonNode approved = json(changeStatus(admin, id, "PENDING").andExpect(status().isOk()));

		assertThat(approved.get("status").asText()).isEqualTo("DESIGN");
		assertThat(approved.get("customerOrder").asBoolean()).isTrue();
		assertThat(approved.get("customOrder").get("designs")).hasSize(1);
		assertThat(json(changeStatus(mover, id, "DESIGN").andExpect(status().isOk())).get("status").asText())
				.isEqualTo("PRINT_READY");
	}

	@Test
	void aPrintFilesLinkCannotBeSetWhileApproving() throws Exception {
		long id = idOf(create(templateOrder()));

		mvc.perform(as(admin, post("/api/orders/changeStatus/" + id)).contentType(MediaType.APPLICATION_JSON)
						.content("{\"expectedStatus\":\"PENDING\",\"printFilesUrl\":\"https://example.com/f\"}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void extensionRequestsStillMoveFromPendingToPrintReady() throws Exception {
		OrderRecord request = extensionRequest();

		assertThat(json(changeStatus(mover, request.getId(), "PENDING").andExpect(status().isOk()))
				.get("status").asText()).isEqualTo("PRINT_READY");
	}

	@Test
	void adminRefusesByCancelling() throws Exception {
		String trackingId = create(templateOrder());

		setExecutionStatus(idOf(trackingId), OrderExecutionStatus.CANCELED);

		JsonNode tracked = track(trackingId);
		assertThat(tracked.get("executionStatus").asText()).isEqualTo("CANCELED");
		assertThat(tracked.get("editable").asBoolean()).isFalse();
	}

	@Test
	void companyAdminsAreNotifiedWithTheCustomersContact() throws Exception {
		jdbc.update("INSERT INTO notification_preference (user_id, type, enabled) VALUES (?, 'CUSTOMER_ORDER_REQUESTED', FALSE)",
				mutedAdmin.getId());

		long id = idOf(create(templateOrder()));

		assertThat(jdbc.queryForList("SELECT user_id FROM notification", Integer.class)).containsExactly(admin.getId());
		JsonNode notification = json(mvc.perform(as(admin, get("/api/notifications?page=0&perPage=10")))
				.andExpect(status().isOk())).get("data").get(0);
		assertThat(notification.get("type").asText()).isEqualTo("CUSTOMER_ORDER_REQUESTED");
		assertThat(notification.get("orderId").asLong()).isEqualTo(id);
		assertThat(notification.get("historyId").asLong())
				.isEqualTo(jdbc.queryForObject("SELECT id FROM order_status_history", Long.class));
		assertThat(notification.get("customerName").asText()).isEqualTo("Ana Anic");
		assertThat(notification.get("customerPhone").asText()).isEqualTo("+381 60 123-456");
	}

	@Test
	void customerOrdersCannotBeCombined() throws Exception {
		OrderRecord request = extensionRequest();
		long id = idOf(create(templateOrder()));
		Map<String, List<Map<String, Object>>> before = snapshot();

		for (List<Long> ids : List.of(List.of(request.getId(), id), List.of(id, request.getId()))) {
			mvc.perform(as(admin, post("/api/orders/combineExtensions")).contentType(MediaType.APPLICATION_JSON)
							.content(mapper.writeValueAsString(map("extensionIds", ids, "name", "c", "description", "d",
									"contactInfo", contact()))))
					.andExpect(status().isBadRequest());
		}

		assertThat(snapshot()).isEqualTo(before);
	}

	@Test
	void staffSeeCustomerOrderData() throws Exception {
		long id = idOf(create(templateOrder()));
		extensionRequest();

		JsonNode details = json(mvc.perform(as(mover, get("/api/orders/get/" + id))).andExpect(status().isOk()));
		JsonNode overview = json(mvc.perform(as(mover, get("/api/orders/fetchPageable?page=0&perPage=10&sortCriteria=creation-date&sort=asc")))
				.andExpect(status().isOk())).get("data");
		JsonNode all = json(mvc.perform(as(mover, get("/api/orders/get"))).andExpect(status().isOk()));

		assertThat(details.get("customerOrder").asBoolean()).isTrue();
		assertThat(details.get("customOrder").get("designs")).hasSize(1);
		assertThat(overview).extracting(o -> o.get("customerOrder").asBoolean()).containsExactly(true, false);
		assertThat(all).extracting(o -> o.get("customOrder").isNull()).containsExactlyInAnyOrder(true, false);
	}

	@Test
	void staffEditKeepsTheCustomerOrderData() throws Exception {
		String trackingId = create(templateOrder());

		JsonNode saved = json(mvc.perform(as(admin, put("/api/orders/" + idOf(trackingId)))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"name\":\"Staff name\",\"description\":\"d\",\"salePrice\":100,\"acquisitionCost\":10,"
								+ "\"priority\":\"HIGH\",\"plannedEndingDate\":\"" + LocalDate.now().plusDays(9) + "\"}"))
				.andExpect(status().isOk()));

		assertThat(saved.get("customerOrder").asBoolean()).isTrue();
		assertThat(saved.get("customOrder").get("designs")).hasSize(1);
		assertThat(row(trackingId)).containsEntry("customer_order", true);
	}

	@Test
	void staffDownloadAFileAsAnAttachment() throws Exception {
		long id = idOf(create(templateOrder(), file("logo", WEBP)));

		var response = mvc.perform(as(mover, get("/api/orders/" + id + "/files/LOGO")))
				.andExpect(status().isOk())
				.andReturn().getResponse();

		assertThat(response.getContentAsByteArray()).isEqualTo(WEBP);
		assertThat(response.getContentType()).isEqualTo("image/webp");
		assertThat(response.getHeader("Content-Disposition"))
				.isEqualTo("attachment; filename=\"logo-" + id + ".webp\"");
		assertThat(response.getHeaders("X-Content-Type-Options")).containsExactly("nosniff");
	}

	@Test
	void fileDownloadIsRefused() throws Exception {
		long id = idOf(create(templateOrder(), file("logo", PNG)));
		Tenant other = tenant("Other", "other-custom", Feature.ORDERS);
		User outsider = user("outsider-custom", other, rolesRepository.findByNameWithPrivileges("company_admin").orElseThrow());

		mvc.perform(as(outsider, get("/api/orders/" + id + "/files/LOGO"))).andExpect(status().isForbidden());
		mvc.perform(as(admin, get("/api/orders/" + id + "/files/REFERENCE"))).andExpect(status().isNotFound());
		mvc.perform(get("/api/orders/" + id + "/files/LOGO")).andExpect(status().isForbidden());
	}

	private void seedCustomerOrders(int count, LocalDateTime createdAt) {
		IntStream.range(0, count).forEach(i -> {
			OrderRecord order = OrderRecord.customerOrder("n", "d", mapper.convertValue(contact(), ContactInfo.class));
			order.setTenant(acme);
			order.setCreationTime(createdAt);
			order.setDeleted(i % 3 == 0);
			order.setExecutionStatus(i % 3 == 1 ? OrderExecutionStatus.CANCELED : OrderExecutionStatus.ACTIVE);
			orderRepository.save(order);
		});
	}

	@Test
	void theThirtyFirstOrderOfTheDayIsRefused() throws Exception {
		seedCustomerOrders(30, LocalDateTime.now().minusHours(23));
		Map<String, List<Map<String, Object>>> before = snapshot();

		submit(templateOrder()).andExpect(status().isTooManyRequests());

		assertThat(snapshot()).isEqualTo(before);
	}

	@Test
	void olderOrdersAndExtensionRequestsDoNotCountAgainstTheDailyLimit() throws Exception {
		seedCustomerOrders(29, LocalDateTime.now().minusHours(1));
		seedCustomerOrders(5, LocalDateTime.now().minusHours(25));
		extensionRequest();
		jdbc.update("UPDATE order_record SET creation_time = ? WHERE extension = TRUE",
				Timestamp.valueOf(LocalDateTime.now()));

		submit(templateOrder()).andExpect(status().isOk());
		submit(templateOrder()).andExpect(status().isTooManyRequests());
	}

	@ParameterizedTest
	@CsvSource({"no custom-order, 403", "no orders, 403", "unknown slug, 404", "inactive, 404"})
	void unavailableTenantOrFeatureSavesNothing(String condition, int expected) throws Exception {
		String url = CREATE_URL;
		switch (condition) {
			case "no custom-order" -> setFeatures(Feature.ORDERS, Feature.ORDER_EXTENSION);
			case "no orders" -> setFeatures(Feature.CUSTOM_ORDER);
			case "unknown slug" -> url = "/api/public/custom-orders/nobody";
			default -> {
				acme.setActive(false);
				acme = tenantRepository.save(acme);
			}
		}

		submitTo(url, templateOrder()).andExpect(status().is(expected));

		assertNothingSaved();
	}

	@ParameterizedTest
	@ValueSource(strings = {"no name", "long name", "size 152", "quantity 0", "quantity 501", "no lines", "101 lines",
			"number 100", "long player name", "long brief", "unknown sport", "no contact", "null design"})
	void invalidFieldsSaveNothing(String problem) throws Exception {
		ObjectNode order = problem.equals("long brief") ? customOrder() : templateOrder();
		switch (problem) {
			case "no name" -> order.remove("name");
			case "long name" -> order.put("name", "a".repeat(101));
			case "size 152" -> firstLine(order).put("size", "152");
			case "quantity 0" -> firstLine(order).put("quantity", 0);
			case "quantity 501" -> firstLine(order).put("quantity", 501);
			case "no lines" -> firstDesign(order).set("lines", list());
			case "101 lines" -> firstDesign(order).set("lines",
					list(IntStream.range(0, 101).mapToObj(i -> line("M", 1)).toArray()));
			case "number 100" -> {
				firstLine(order).put("number", "100");
				firstLine(order).put("quantity", 1);
			}
			case "long player name" -> {
				firstLine(order).put("playerName", "a".repeat(21));
				firstLine(order).put("quantity", 1);
			}
			case "long brief" -> order.put("designBrief", "a".repeat(2001));
			case "unknown sport" -> order.put("sport", "HOCKEY");
			case "no contact" -> order.remove("contactInfo");
			default -> order.set("designs", list((Object) null));
		}

		submit(order).andExpect(status().isBadRequest());

		assertNothingSaved();
	}

	@Test
	void theLargestAllowedValuesAreAccepted() throws Exception {
		ObjectNode order = customOrder();
		order.put("name", "a".repeat(100));
		order.put("designBrief", "b".repeat(2000));
		ArrayNode lines = list(IntStream.range(0, 99).mapToObj(i -> line("M", 500)).toArray());
		ObjectNode named = line("S", 1);
		named.put("playerName", "c".repeat(20));
		named.put("number", "99");
		lines.add(named);
		firstDesign(order).set("lines", lines);

		assertThat(row(create(order)).get("description"))
				.isEqualTo("Football full kit, custom design, 49501 pieces");
	}

	@ParameterizedTest
	@ValueSource(strings = {"only away", "two home players", "basketball goalkeeper", "no designs"})
	void invalidDesignSetsSaveNothing(String designs) throws Exception {
		ObjectNode order = templateOrder();
		ObjectNode home = design("HOME", "PLAYER", line("M", 1));
		switch (designs) {
			case "only away" -> order.set("designs", list(design("AWAY", "PLAYER", line("M", 1))));
			case "two home players" -> order.set("designs", list(home, home));
			case "basketball goalkeeper" -> {
				order.put("sport", "BASKETBALL");
				order.set("designs", list(home, design("HOME", "GOALKEEPER", line("M", 1))));
			}
			default -> order.set("designs", list());
		}

		submit(order).andExpect(status().isBadRequest());

		assertNothingSaved();
	}

	@ParameterizedTest
	@ValueSource(strings = {"template with brief", "template with reference", "template without key",
			"template without name", "custom without brief", "custom with template key"})
	void inputThatDoesNotFitTheDesignTypeSavesNothing(String input) throws Exception {
		ObjectNode order = input.startsWith("template") ? templateOrder() : customOrder();
		MockMultipartFile[] files = {};
		switch (input) {
			case "template with brief" -> order.put("designBrief", "please");
			case "template with reference" -> files = new MockMultipartFile[]{file("reference", PNG)};
			case "template without key" -> firstDesign(order).remove("templateKey");
			case "template without name" -> firstDesign(order).remove("templateName");
			case "custom without brief" -> order.remove("designBrief");
			default -> firstDesign(order).put("templateKey", "stripes-1");
		}

		submit(order, files).andExpect(status().isBadRequest());

		assertNothingSaved();
	}

	@ParameterizedTest
	@ValueSource(strings = {"playerName", "number"})
	void namedOrNumberedLineWithSeveralPiecesIsRejected(String field) throws Exception {
		ObjectNode order = templateOrder();
		firstLine(order).put(field, "7");
		firstLine(order).put("quantity", 2);

		submit(order).andExpect(status().isBadRequest());

		assertNothingSaved();
	}

	@ParameterizedTest
	@ValueSource(strings = {"svg", "pdf", "empty", "text", "wave"})
	void unsupportedFilesSaveNothing(String kind) throws Exception {
		byte[] bytes = switch (kind) {
			case "svg" -> "<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes(StandardCharsets.UTF_8);
			case "pdf" -> "%PDF-1.7".getBytes(StandardCharsets.UTF_8);
			case "empty" -> new byte[0];
			case "wave" -> "RIFF\u0001\u0000\u0000\u0000WAVEfmt ".getBytes(StandardCharsets.UTF_8);
			default -> "just some text".getBytes(StandardCharsets.UTF_8);
		};

		submit(templateOrder(), file("logo", bytes)).andExpect(status().isBadRequest());
		submit(customOrder(), file("reference", bytes)).andExpect(status().isBadRequest());

		assertNothingSaved();
	}

	@Test
	void aMissingOrderPartIsABadRequest() throws Exception {
		mvc.perform(multipart(CREATE_URL).file(file("logo", PNG))).andExpect(status().isBadRequest());
	}

	@Test
	void aBodyThatIsNotMultipartIsAnUnsupportedMediaType() throws Exception {
		mvc.perform(post(CREATE_URL).contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isUnsupportedMediaType());
	}

	@ParameterizedTest
	@CsvSource({"DESIGN, ACTIVE", "PENDING, CANCELED", "PENDING, ARCHIVED"})
	void anOrderThatIsNoLongerEditableIsAConflict(OrderStatus stage, OrderExecutionStatus execution) throws Exception {
		ObjectNode order = templateOrder();
		String trackingId = create(order);
		jdbc.update("UPDATE order_record SET status = ?, execution_status = ?", stage.name(), execution.name());

		assertEditRefused(trackingId, editOf(order), 409);
	}

	@ParameterizedTest
	@ValueSource(strings = {"added design", "replaced design", "duplicate design", "named line with two", "no brief"})
	void invalidEditsChangeNothing(String problem) throws Exception {
		ObjectNode order = problem.equals("no brief") ? customOrder() : templateOrder();
		String trackingId = create(order);
		ObjectNode edit = editOf(order);
		Object home = firstDesign(edit);
		Object away = map("variant", "AWAY", "kitRole", "PLAYER", "lines", list(line("M", 1)));
		switch (problem) {
			case "added design" -> edit.set("designs", list(home, away));
			case "replaced design" -> edit.set("designs", list(away));
			case "duplicate design" -> edit.set("designs", list(home, home));
			case "named line with two" -> firstLine(edit).put("playerName", "Ana");
			default -> edit.remove("designBrief");
		}
		if (problem.equals("named line with two")) {
			firstLine(edit).put("quantity", 2);
		}

		assertEditRefused(trackingId, edit, 400);
	}

	@ParameterizedTest
	@ValueSource(strings = {"unknown", "other tenant", "extension", "deleted"})
	void editTargetNotFound(String target) throws Exception {
		ObjectNode order = templateOrder();
		String trackingId = create(order);
		switch (target) {
			case "unknown" -> trackingId = "nothing0";
			case "other tenant" -> {
				Tenant other = tenant("Other", "other-custom", Feature.CUSTOM_ORDER, Feature.ORDERS);
				jdbc.update("UPDATE order_record SET tenant_id = ?", other.getId());
			}
			case "extension" -> trackingId = extensionRequest().getTrackingId();
			default -> jdbc.update("UPDATE order_record SET deleted = TRUE");
		}

		assertEditRefused(trackingId, editOf(order), 404);
	}

	@Test
	void editAfterTheFeatureIsTurnedOffIsForbiddenAndStaffKeepAccess() throws Exception {
		ObjectNode order = templateOrder();
		String trackingId = create(order);
		setFeatures(Feature.ORDERS);

		assertEditRefused(trackingId, editOf(order), 403);

		mvc.perform(as(admin, get("/api/orders/get/" + idOf(trackingId)))).andExpect(status().isOk());
	}

	@Test
	void editIsForbiddenForATenantThatKeepsOrderExtensionButNotCustomOrder() throws Exception {
		ObjectNode order = templateOrder();
		String trackingId = create(order);
		setFeatures(Feature.ORDERS, Feature.ORDER_EXTENSION);

		assertEditRefused(trackingId, editOf(order), 403);
	}

	@Test
	void anotherTenantsOrderPastPendingIsNotFound() throws Exception {
		ObjectNode order = templateOrder();
		String trackingId = create(order);
		Tenant other = tenant("Other", "other-custom", Feature.CUSTOM_ORDER, Feature.ORDERS);
		jdbc.update("UPDATE order_record SET tenant_id = ?, status = 'DESIGN'", other.getId());

		assertEditRefused(trackingId, editOf(order), 404);
	}

	@ParameterizedTest
	@CsvSource({"size, 0", "size, '\"1\"'", "size, '\"m\"'", "variant, 0", "kitRole, '\"0\"'", "sport, 0",
			"itemType, '\"1\"'", "designType, 0"})
	void enumPositionsAreNotAcceptedInPlaceOfNames(String field, String json) throws Exception {
		Object value = mapper.readValue(json, Object.class);
		ObjectNode order = templateOrder();
		ObjectNode target = switch (field) {
			case "size" -> firstLine(order);
			case "variant", "kitRole" -> firstDesign(order);
			default -> order;
		};
		set(target, field, value);

		submit(order).andExpect(status().isBadRequest());

		assertNothingSaved();
	}

	@ParameterizedTest
	@CsvSource({"size, 0", "size, '\"1\"'", "variant, 0", "kitRole, 0"})
	void anEditCannotUseEnumPositionsEither(String field, String json) throws Exception {
		ObjectNode order = templateOrder();
		String trackingId = create(order);
		ObjectNode edit = editOf(order);
		set(field.equals("size") ? firstLine(edit) : firstDesign(edit), field, mapper.readValue(json, Object.class));

		assertEditRefused(trackingId, edit, 400);
	}

	@Test
	void aSuperadminActingForTheTenantApproves() throws Exception {
		long id = idOf(create(templateOrder()));
		User root = new User("Root", "root-custom", "pw");
		root.setSuperadmin(true);
		root = userRepository.save(root);
		String token = jwtService.generateToken(new HashMap<>(Map.of("superadmin", true)), root);

		JsonNode approved = json(mvc.perform(post("/api/orders/changeStatus/" + id)
						.header("Authorization", "Bearer " + token)
						.header("X-Tenant-Id", acme.getId())
						.contentType(MediaType.APPLICATION_JSON).content("{\"expectedStatus\":\"PENDING\"}"))
				.andExpect(status().isOk()));

		assertThat(approved.get("status").asText()).isEqualTo("DESIGN");
	}

	@Test
	void onlyAdminsApprove() throws Exception {
		String trackingId = create(templateOrder());

		changeStatus(mover, idOf(trackingId), "PENDING").andExpect(status().isForbidden());

		assertThat(row(trackingId)).containsEntry("status", "PENDING");
	}

	@Test
	void staleApprovalIsAConflict() throws Exception {
		long id = idOf(create(templateOrder()));
		changeStatus(admin, id, "PENDING").andExpect(status().isOk());

		changeStatus(admin, id, "PENDING").andExpect(status().isConflict());
	}
}
