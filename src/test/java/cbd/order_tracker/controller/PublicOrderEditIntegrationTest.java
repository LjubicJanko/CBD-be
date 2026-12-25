package cbd.order_tracker.controller;

import cbd.order_tracker.model.ContactInfo;
import cbd.order_tracker.model.OrderExecutionStatus;
import cbd.order_tracker.model.OrderRecord;
import cbd.order_tracker.model.OrderStatus;
import cbd.order_tracker.model.Tenant;
import cbd.order_tracker.model.dto.request.OrderExtensionReqDto;
import cbd.order_tracker.model.enums.Feature;
import cbd.order_tracker.repository.OrderRepository;
import cbd.order_tracker.repository.TenantRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.jpa.properties.hibernate.session_factory.statement_inspector="
		+ "cbd.order_tracker.controller.OrderContactEditIntegrationTest$RecordedSql")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PublicOrderEditIntegrationTest {

	@Autowired
	private MockMvc mvc;
	@Autowired
	private ObjectMapper mapper;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private TenantRepository tenantRepository;
	@Autowired
	private OrderRepository orderRepository;

	private Tenant acme;

	@BeforeEach
	void setup() {
		wipe();
		acme = tenant("Acme", "acme-public");
	}

	private Tenant tenant(String name, String slug) {
		Tenant tenant = new Tenant(name, slug);
		tenant.setActive(true);
		tenant.setFeatures(new HashSet<>(Set.of(Feature.ORDER_EXTENSION.getKey())));
		return tenantRepository.save(tenant);
	}

	@AfterEach
	void cleanup() {
		wipe();
	}

	private void wipe() {
		for (String table : List.of("notification", "notification_preference", "order_status_history_related_names",
				"order_status_history", "order_alias_ids", "payment", "order_record", "users_roles", "users",
				"roles_privileges", "role", "privilege", "tenant")) {
			jdbc.update("DELETE FROM " + table);
		}
	}

	private OrderRecord order(OrderStatus stage, OrderExecutionStatus execution, boolean extension) {
		ContactInfo contactInfo = new ContactInfo();
		contactInfo.setFullName("Old Name");
		contactInfo.setPhoneNumber("111111");
		contactInfo.setAddress("Old 1");
		contactInfo.setZipCode("21000");
		contactInfo.setCity("Novi Sad");
		OrderExtensionReqDto dto = new OrderExtensionReqDto();
		dto.setName("jersey");
		dto.setDescription("blue");
		dto.setContactInfo(contactInfo);
		OrderRecord order = new OrderRecord(dto);
		order.setTenant(acme);
		order.setStatus(stage);
		order.setExecutionStatus(execution);
		order.setExtension(extension);
		order.setAliasIds(new ArrayList<>(List.of("alias-" + order.getTrackingId())));
		return orderRepository.save(order);
	}

	private OrderRecord pendingRequest() {
		return order(OrderStatus.PENDING, OrderExecutionStatus.ACTIVE, true);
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

	private MockHttpServletRequestBuilder edit(String kind, String publicId, Map<String, String> contact)
			throws JsonProcessingException {
		boolean full = kind.equals("full");
		Object body = full ? Map.of("name", "shirt", "description", "red", "contactInfo", contact) : contact;
		String path = full ? "edit" : "editContactInfo";
		return put("/api/orderExtend/acme-public/" + path + "/" + publicId)
				.contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body));
	}

	private static String publicId(OrderRecord order, String idKind) {
		return idKind.equals("alias") ? order.getAliasIds().get(0) : order.getTrackingId();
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

	private void assertRefused(MockHttpServletRequestBuilder request, int expected) throws Exception {
		Map<String, List<Map<String, Object>>> before = snapshot();
		mvc.perform(request).andExpect(status().is(expected));
		assertThat(snapshot()).isEqualTo(before);
	}

	@ParameterizedTest
	@CsvSource({"full, tracking", "full, alias", "contact, tracking", "contact, alias"})
	void customerEditsTheirPendingRequest(String kind, String idKind) throws Exception {
		OrderRecord order = pendingRequest();

		mvc.perform(edit(kind, publicId(order, idKind), contact())).andExpect(status().isOk());

		assertThat(row(order))
				.containsEntry("full_name", "Ana Anic")
				.containsEntry("city", "Beograd")
				.containsEntry("name", kind.equals("full") ? "shirt" : "jersey")
				.containsEntry("status", "PENDING")
				.containsEntry("execution_status", "ACTIVE");
	}

	@ParameterizedTest
	@CsvSource({
			"PENDING, ACTIVE, false, full", "PENDING, ACTIVE, false, contact",
			"DESIGN, ACTIVE, true, full", "DESIGN, ACTIVE, true, contact",
			"PENDING, PAUSED, true, full", "PENDING, PAUSED, true, contact",
			"PENDING, CANCELED, true, full", "PENDING, CANCELED, true, contact"
	})
	void editIsAConflictUnlessTheOrderIsAPendingActiveRequest(OrderStatus stage, OrderExecutionStatus execution,
			boolean extension, String kind) throws Exception {
		OrderRecord order = order(stage, execution, extension);

		assertRefused(edit(kind, order.getTrackingId(), contact()), 409);
		assertRefused(edit(kind, publicId(order, "alias"), contact()), 409);
	}

	@ParameterizedTest
	@CsvSource(nullValues = "missing", value = {
			"full, zipCode, 123",
			"contact, fullName, '  '",
			"contact, phoneNumber, not-a-phone",
			"contact, zipCode, 123",
			"contact, city, ''",
			"contact, address, missing"
	})
	void invalidContactDetailsAreRejected(String kind, String field, String value) throws Exception {
		Map<String, String> contact = contact();
		contact.put(field, value);

		assertRefused(edit(kind, pendingRequest().getTrackingId(), contact), 400);
	}

	@ParameterizedTest
	@CsvSource({"full", "contact"})
	void unknownIdIsNotFound(String kind) throws Exception {
		assertRefused(edit(kind, "nothing", contact()), 404);
	}

	@ParameterizedTest
	@CsvSource({"full, tracking", "full, alias", "contact, tracking", "contact, alias"})
	void idOfAnotherCompanyIsNotFound(String kind, String idKind) throws Exception {
		OrderRecord foreign = pendingRequest();
		foreign.setTenant(tenant("Other", "other-public"));
		orderRepository.save(foreign);

		assertRefused(edit(kind, publicId(foreign, idKind), contact()), 404);
	}

	@ParameterizedTest
	@CsvSource({"full, tracking", "full, alias", "contact, tracking", "contact, alias"})
	void statusIsCheckedOnARowReadWithAPessimisticWriteLock(String kind, String idKind) throws Exception {
		OrderRecord order = pendingRequest();
		OrderContactEditIntegrationTest.RecordedSql.STATEMENTS.clear();

		mvc.perform(edit(kind, publicId(order, idKind), contact())).andExpect(status().isOk());

		assertThat(OrderContactEditIntegrationTest.RecordedSql.STATEMENTS)
				.filteredOn(sql -> sql.startsWith("select") && sql.contains(".execution_status"))
				.isNotEmpty()
				.allSatisfy(sql -> assertThat(sql).contains("for update"));
	}
}
