package cbd.order_tracker.contract;

import cbd.order_tracker.controller.AttendanceController;
import cbd.order_tracker.controller.AuthenticationController;
import cbd.order_tracker.controller.BannersController;
import cbd.order_tracker.controller.NotificationController;
import cbd.order_tracker.controller.OrderController;
import cbd.order_tracker.controller.OrderExtensionController;
import cbd.order_tracker.controller.PlatformController;
import cbd.order_tracker.controller.ProfileController;
import cbd.order_tracker.controller.PublicController;
import cbd.order_tracker.controller.ReportController;
import cbd.order_tracker.controller.UserController;
import cbd.order_tracker.exceptions.GlobalExceptionHandler;
import cbd.order_tracker.exceptions.NotificationNotFoundException;
import cbd.order_tracker.exceptions.OrderNotFoundException;
import cbd.order_tracker.model.Banner;
import cbd.order_tracker.model.ContactInfo;
import cbd.order_tracker.model.NotificationActorType;
import cbd.order_tracker.model.NotificationType;
import cbd.order_tracker.model.OrderExecutionStatus;
import cbd.order_tracker.model.OrderPriority;
import cbd.order_tracker.model.OrderStatus;
import cbd.order_tracker.model.PaymentMethod;
import cbd.order_tracker.model.Privilege;
import cbd.order_tracker.model.Role;
import cbd.order_tracker.model.dto.request.BannerReqDto;
import cbd.order_tracker.model.dto.request.ChangePasswordDto;
import cbd.order_tracker.model.dto.request.EditContactInfoReqDto;
import cbd.order_tracker.model.dto.request.EditPaymentRequestDto;
import cbd.order_tracker.model.dto.request.LoginUserDto;
import cbd.order_tracker.model.dto.request.NotificationPreferenceReqDto;
import cbd.order_tracker.model.dto.request.OrderExtensionReqDto;
import cbd.order_tracker.model.dto.request.OrderRequestDto;
import cbd.order_tracker.model.dto.request.PaymentRequestDto;
import cbd.order_tracker.model.dto.request.RegisterUserDto;
import cbd.order_tracker.model.dto.response.AttendanceEmployeeDto;
import cbd.order_tracker.model.dto.response.BannerResDto;
import cbd.order_tracker.model.dto.response.DeadlineCountsDto;
import cbd.order_tracker.model.dto.response.LoginResponse;
import cbd.order_tracker.model.dto.response.NotificationDto;
import cbd.order_tracker.model.dto.response.NotificationPreferenceDto;
import cbd.order_tracker.model.dto.response.OrderDTO;
import cbd.order_tracker.model.dto.response.OrderExtensionDto;
import cbd.order_tracker.model.dto.response.OrderOverviewDto;
import cbd.order_tracker.model.dto.response.OrderStatusHistoryDTO;
import cbd.order_tracker.model.dto.response.OrderTrackingDTO;
import cbd.order_tracker.model.dto.response.PageableResponse;
import cbd.order_tracker.model.dto.response.PaymentDto;
import cbd.order_tracker.model.dto.response.PaymentReportRowDto;
import cbd.order_tracker.model.dto.response.PaymentsReportDto;
import cbd.order_tracker.model.dto.response.PaymentsTotalsDto;
import cbd.order_tracker.model.dto.response.PrivilegeDto;
import cbd.order_tracker.model.dto.response.RoleDto;
import cbd.order_tracker.model.dto.response.TenantLogoDto;
import cbd.order_tracker.model.dto.response.UnreadCountDto;
import cbd.order_tracker.model.dto.response.UpdatePaymentsResponse;
import cbd.order_tracker.model.dto.response.UserDto;
import cbd.order_tracker.model.enums.PageType;
import cbd.order_tracker.service.AttendanceService;
import cbd.order_tracker.service.AuthenticationService;
import cbd.order_tracker.service.BannerService;
import cbd.order_tracker.service.NotificationService;
import cbd.order_tracker.service.OrderService;
import cbd.order_tracker.service.PlatformService;
import cbd.order_tracker.service.ReportService;
import cbd.order_tracker.service.UserService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.http.converter.ByteArrayHttpMessageConverter;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ApiContractTest {

	private final ObjectMapper mapper = Jackson2ObjectMapperBuilder.json()
			.featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
			.build();

	private OrderService orderService;
	private AuthenticationService authenticationService;
	private UserService userService;
	private PlatformService platformService;
	private BannerService bannerService;
	private NotificationService notificationService;
	private ReportService reportService;
	private MockMvc mvc;

	@BeforeEach
	void setup() {
		orderService = mock(OrderService.class);
		authenticationService = mock(AuthenticationService.class);
		userService = mock(UserService.class);
		platformService = mock(PlatformService.class);
		bannerService = mock(BannerService.class);
		notificationService = mock(NotificationService.class);
		reportService = mock(ReportService.class);
		mvc = MockMvcBuilders.standaloneSetup(
						new OrderController(orderService),
						new OrderExtensionController(orderService),
						new AuthenticationController(authenticationService),
						new UserController(userService),
						new ProfileController(userService, authenticationService, platformService),
						new PlatformController(platformService),
						new PublicController(platformService),
						new BannersController(bannerService),
						new NotificationController(notificationService),
						new ReportController(reportService),
						new AttendanceController(mock(AttendanceService.class), userService))
				.setControllerAdvice(new GlobalExceptionHandler())
				.setMessageConverters(new ByteArrayHttpMessageConverter(), new MappingJackson2HttpMessageConverter(mapper))
				.build();
	}

	private static Role role() {
		Privilege privilege = new Privilege("order-create");
		privilege.setId(3L);
		Role role = new Role("company_admin");
		role.setId(2L);
		role.setPrivileges(Set.of(privilege));
		return role;
	}

	private static UserDto user() {
		UserDto user = new UserDto();
		user.setId(1);
		user.setFullName("Ana Anic");
		user.setUsername("ana");
		user.setCreatedAt(LocalDateTime.parse("2026-12-01T10:15:30"));
		user.setRoles(Set.of(new RoleDto(2L, "company_admin", Set.of(new PrivilegeDto(3L, "order-create")))));
		return user;
	}

	private static PaymentDto payment() {
		return new PaymentDto(5L, "Marko", new BigDecimal("12.50"), LocalDate.parse("2026-09-01"), PaymentMethod.CASH, "x");
	}

	private static ContactInfo contactInfo() {
		ContactInfo ci = new ContactInfo();
		ci.setFullName("Ana Anic");
		ci.setPhoneNumber("+381 60 123456");
		ci.setAddress("Ulica 1");
		ci.setZipCode("11000");
		ci.setCity("Beograd");
		return ci;
	}

	private static OrderStatusHistoryDTO historyEntry() {
		OrderStatusHistoryDTO h = new OrderStatusHistoryDTO();
		h.setId(9L);
		h.setStatus(OrderStatus.DESIGN);
		h.setCreationTime(LocalDateTime.parse("2026-12-01T10:15:30"));
		return h;
	}

	private static OrderDTO order() {
		OrderDTO o = new OrderDTO();
		o.setId(7L);
		o.setName("Dres");
		o.setStatus(OrderStatus.DESIGN);
		o.setPriority(OrderPriority.HIGH);
		o.setExecutionStatus(OrderExecutionStatus.ACTIVE);
		o.setPlannedEndingDate(LocalDate.parse("2026-12-24"));
		o.setStatusHistory(List.of(historyEntry()));
		o.setPayments(List.of(payment()));
		o.setContactInfo(contactInfo());
		return o;
	}

	private JsonNode json(ResultActions result) throws Exception {
		MvcResult r = result.andReturn();
		return mapper.readTree(r.getResponse().getContentAsString());
	}

	private static Set<String> keys(JsonNode node) {
		Set<String> keys = new TreeSet<>();
		for (Iterator<String> it = node.fieldNames(); it.hasNext(); ) {
			keys.add(it.next());
		}
		return keys;
	}

	private static final Set<String> USER_KEYS = Set.of("id", "fullName", "username", "createdAt", "roles", "superadmin");
	private static final Set<String> ROLE_KEYS = Set.of("id", "name", "privileges");
	private static final Set<String> PRIVILEGE_KEYS = Set.of("id", "name");
	private static final Set<String> PAYMENT_KEYS = Set.of("id", "payer", "amount", "paymentDate", "paymentMethod", "note");
	private static final Set<String> ORDER_KEYS = Set.of(
			"id", "name", "description", "note", "internalNote", "plannedEndingDate", "deadlineStatus", "pausingComment", "status",
			"priority", "executionStatus", "trackingId", "statusHistory", "payments", "legalEntity",
			"acquisitionCost", "salePrice", "salePriceWithTax", "priceDifference", "amountPaid", "amountLeftToPay",
			"postalCode", "postalService", "printFilesUrl", "contactInfo", "extension", "customerOrder", "customOrder");
	private static final Set<String> HISTORY_KEYS = Set.of(
			"id", "status", "executionStatus", "previousExecutionStatus", "closingComment", "creationTime", "user",
			"postalCode", "postalService", "printFilesUrl", "eventType", "relatedOrderNames");
	private static final Set<String> BANNER_KEYS = Set.of("id", "title", "text", "titleEn", "textEn", "activePages");
	private static final Set<String> CONTACT_KEYS = Set.of("fullName", "phoneNumber", "address", "zipCode", "city");

	private static void assertUserShape(JsonNode user) {
		assertThat(keys(user)).isEqualTo(USER_KEYS);
		assertThat(user.get("createdAt").asText()).isEqualTo("2026-12-01T10:15:30");
		JsonNode role = user.get("roles").get(0);
		assertThat(keys(role)).isEqualTo(ROLE_KEYS);
		assertThat(role.get("name").asText()).isEqualTo("company_admin");
		assertThat(keys(role.get("privileges").get(0))).isEqualTo(PRIVILEGE_KEYS);
	}

	@Test
	void login() throws Exception {
		LoginResponse response = new LoginResponse(1, "jwt", 3600000L, List.of(role()), "Ana Anic", "ana", 4L, "acme", false);
		response.setFeatures(Set.of("orders"));
		when(authenticationService.login(any())).thenReturn(response);

		JsonNode body = json(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content("{\"username\":\"ana\",\"password\":\"secret\"}")).andExpect(status().isOk()));

		ArgumentCaptor<LoginUserDto> captor = ArgumentCaptor.forClass(LoginUserDto.class);
		verify(authenticationService).login(captor.capture());
		assertThat(captor.getValue().getUsername()).isEqualTo("ana");
		assertThat(captor.getValue().getPassword()).isEqualTo("secret");
		assertThat(keys(body)).isEqualTo(Set.of("id", "token", "expiresIn", "roles", "privileges", "name", "username",
				"tenantId", "tenantSlug", "tenantLogoUrl", "superadmin", "features", "tenantAccentColor",
				"tenantBackgroundColor", "tenantTextColor", "tenantMutedTextColor", "tenantSubtleTextColor"));
		assertThat(body.get("roles").get(0).asText()).isEqualTo("company_admin");
		assertThat(body.get("privileges").get(0).asText()).isEqualTo("order-create");
	}

	@Test
	void currentUserIsAUserDto() throws Exception {
		when(userService.currentUser()).thenReturn(user());

		assertUserShape(json(mvc.perform(get("/api/users/me")).andExpect(status().isOk())));
	}

	@Test
	void allUsersAreUserDtos() throws Exception {
		when(userService.allUsers()).thenReturn(List.of(user()));

		assertUserShape(json(mvc.perform(get("/api/profile/admin/allUsers")).andExpect(status().isOk())).get(0));
	}

	@Test
	void attendanceEmployeesExposeOnlyIdAndNames() throws Exception {
		when(userService.attendanceEmployees()).thenReturn(List.of(new AttendanceEmployeeDto(1, "Ana Anic", "ana")));

		JsonNode body = json(mvc.perform(get("/api/attendance/employees")).andExpect(status().isOk()));

		assertThat(keys(body.get(0))).isEqualTo(Set.of("id", "fullName", "username"));
		assertThat(body.get(0).get("id").asInt()).isEqualTo(1);
		assertThat(body.get(0).get("fullName").asText()).isEqualTo("Ana Anic");
		assertThat(body.get(0).get("username").asText()).isEqualTo("ana");
	}

	@Test
	void signupBindsTheFormAndReturnsAUserDto() throws Exception {
		when(authenticationService.signup(any())).thenReturn(user());

		JsonNode body = json(mvc.perform(post("/api/profile/signup").contentType(MediaType.APPLICATION_JSON)
				.content("{\"username\":\"ana\",\"password\":\"secret\",\"fullName\":\"Ana Anic\",\"role\":\"company_admin\"}"))
				.andExpect(status().isOk()));

		ArgumentCaptor<RegisterUserDto> captor = ArgumentCaptor.forClass(RegisterUserDto.class);
		verify(authenticationService).signup(captor.capture());
		assertThat(captor.getValue().getUsername()).isEqualTo("ana");
		assertThat(captor.getValue().getPassword()).isEqualTo("secret");
		assertThat(captor.getValue().getFullName()).isEqualTo("Ana Anic");
		assertThat(captor.getValue().getRole()).isEqualTo("company_admin");
		assertUserShape(body);
	}

	@Test
	void signupWithABlankFieldIs400() throws Exception {
		JsonNode body = json(mvc.perform(post("/api/profile/signup").contentType(MediaType.APPLICATION_JSON)
				.content("{\"username\":\"ana\",\"password\":\"\",\"fullName\":\"Ana Anic\",\"role\":\"company_admin\"}"))
				.andExpect(status().isBadRequest()));

		assertThat(body.get("description").asText()).contains("password");
	}

	@Test
	void platformCreateUserReturnsAUserDto() throws Exception {
		when(platformService.createUserForTenant(eq(4L), any())).thenReturn(user());

		assertUserShape(json(mvc.perform(post("/api/platform/tenants/4/users").contentType(MediaType.APPLICATION_JSON)
				.content("{\"username\":\"ana\",\"password\":\"secret\",\"fullName\":\"Ana Anic\",\"role\":\"company_admin\"}"))
				.andExpect(status().isOk())));
	}

	@Test
	void changePasswordBindsTheForm() throws Exception {
		when(authenticationService.changePassword(any())).thenReturn(user());

		mvc.perform(put("/api/profile/change-password").contentType(MediaType.APPLICATION_JSON)
				.content("{\"username\":\"ana\",\"oldPassword\":\"a\",\"newPassword\":\"b\"}")).andExpect(status().isOk());

		ArgumentCaptor<ChangePasswordDto> captor = ArgumentCaptor.forClass(ChangePasswordDto.class);
		verify(authenticationService).changePassword(captor.capture());
		assertThat(captor.getValue().getOldPassword()).isEqualTo("a");
		assertThat(captor.getValue().getNewPassword()).isEqualTo("b");
	}

	private static final String CREATE_ORDER_JSON = """
			{"name":"Dres","description":"10 kom","note":"n","internalNote":true,"plannedEndingDate":"2026-12-24",
			 "legalEntity":true,"acquisitionCost":40,"salePrice":100,"priority":"HIGH"}
			""";

	@Test
	void createOrder() throws Exception {
		when(orderService.createOrder(any())).thenReturn(order());

		JsonNode body = json(mvc.perform(post("/api/orders/create").contentType(MediaType.APPLICATION_JSON)
				.content(CREATE_ORDER_JSON)).andExpect(status().isOk()));

		ArgumentCaptor<OrderRequestDto> captor = ArgumentCaptor.forClass(OrderRequestDto.class);
		verify(orderService).createOrder(captor.capture());
		OrderRequestDto dto = captor.getValue();
		assertThat(dto.getName()).isEqualTo("Dres");
		assertThat(dto.getDescription()).isEqualTo("10 kom");
		assertThat(dto.getNote()).isEqualTo("n");
		assertThat(dto.getInternalNote()).isTrue();
		assertThat(dto.getPlannedEndingDate()).isEqualTo(LocalDate.parse("2026-12-24"));
		assertThat(dto.isLegalEntity()).isTrue();
		assertThat(dto.getAcquisitionCost()).isEqualByComparingTo("40");
		assertThat(dto.getSalePrice()).isEqualByComparingTo("100");
		assertThat(dto.getPriority()).isEqualTo(OrderPriority.HIGH);

		assertThat(keys(body)).isEqualTo(ORDER_KEYS);
		assertThat(body.get("plannedEndingDate").asText()).isEqualTo("2026-12-24");
		assertThat(keys(body.get("statusHistory").get(0))).isEqualTo(HISTORY_KEYS);
		assertThat(keys(body.get("contactInfo"))).isEqualTo(CONTACT_KEYS);
		assertThat(keys(body.get("payments").get(0))).isEqualTo(PAYMENT_KEYS);
	}

	@Test
	void createOrderWithoutASalePriceIs400() throws Exception {
		JsonNode body = json(mvc.perform(post("/api/orders/create").contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Dres\"}")).andExpect(status().isBadRequest()));

		assertThat(body.get("description").asText()).contains("salePrice");
	}

	@Test
	void updateOrderAcceptsTheFullOrderTheFrontendSendsBack() throws Exception {
		when(orderService.updateOrder(eq(7L), any())).thenReturn(order());
		com.fasterxml.jackson.databind.node.ObjectNode order = mapper.valueToTree(order());
		order.put("name", "Novi dres");
		order.put("salePrice", 150);
		order.put("acquisitionCost", 40);
		String body = mapper.writeValueAsString(order);

		mvc.perform(put("/api/orders/7").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isOk());

		ArgumentCaptor<OrderRequestDto> captor = ArgumentCaptor.forClass(OrderRequestDto.class);
		verify(orderService).updateOrder(eq(7L), captor.capture());
		assertThat(captor.getValue().getName()).isEqualTo("Novi dres");
		assertThat(captor.getValue().getSalePrice()).isEqualByComparingTo("150");
		assertThat(captor.getValue().getPriority()).isEqualTo(OrderPriority.HIGH);
	}

	@Test
	void updateOrderWithoutASalePriceReachesTheService() throws Exception {
		when(orderService.updateOrder(eq(7L), any())).thenReturn(order());

		mvc.perform(put("/api/orders/7").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Dres\",\"acquisitionCost\":40}"))
				.andExpect(status().isOk());

		ArgumentCaptor<OrderRequestDto> captor = ArgumentCaptor.forClass(OrderRequestDto.class);
		verify(orderService).updateOrder(eq(7L), captor.capture());
		assertThat(captor.getValue().getSalePrice()).isNull();
	}

	@Test
	void getOrder() throws Exception {
		when(orderService.getOrderById(7L)).thenReturn(order());

		assertThat(keys(json(mvc.perform(get("/api/orders/get/7")).andExpect(status().isOk())))).isEqualTo(ORDER_KEYS);
	}

	@Test
	void editContactInfoBindsTheFlatContactBodyAndReturnsAnOrder() throws Exception {
		when(orderService.editOrderContactInfo(eq(7L), any())).thenReturn(order());

		JsonNode body = json(mvc.perform(put("/api/orders/editContactInfo/7").contentType(MediaType.APPLICATION_JSON)
				.content(mapper.writeValueAsString(contactInfo()))).andExpect(status().isOk()));

		ArgumentCaptor<EditContactInfoReqDto> captor = ArgumentCaptor.forClass(EditContactInfoReqDto.class);
		verify(orderService).editOrderContactInfo(eq(7L), captor.capture());
		assertThat(captor.getValue().toContactInfo()).isEqualTo(contactInfo());
		assertThat(keys(body)).isEqualTo(ORDER_KEYS);
		assertThat(keys(body.get("contactInfo"))).isEqualTo(CONTACT_KEYS);
	}

	@Test
	void changeStatusBindsTheBodyTheFrontendSends() throws Exception {
		when(orderService.changeStatus(anyLong(), any(), any(), any(), any(), any())).thenReturn(order());

		mvc.perform(post("/api/orders/changeStatus/7").contentType(MediaType.APPLICATION_JSON)
						.content("{\"closingComment\":\"ok\",\"postalCode\":\"\",\"postalService\":\"\",\"printFilesUrl\":null,"
								+ "\"expectedStatus\":\"SEWING\"}"))
				.andExpect(status().isOk());

		verify(orderService).changeStatus(7L, "ok", "", "", null, OrderStatus.SEWING);
	}

	@Test
	void changeStatusBindsTheExpectedStage() throws Exception {
		when(orderService.changeStatus(anyLong(), any(), any(), any(), any(), any())).thenReturn(order());

		mvc.perform(post("/api/orders/changeStatus/7").contentType(MediaType.APPLICATION_JSON)
						.content("{\"expectedStatus\":\"PRINTING\"}"))
				.andExpect(status().isOk());

		verify(orderService).changeStatus(7L, null, null, null, null, OrderStatus.PRINTING);
	}

	@ParameterizedTest
	@ValueSource(strings = {"{}", "{\"expectedStatus\":null}"})
	void changeStatusWithoutTheExpectedStageIsA400(String content) throws Exception {
		JsonNode body = json(mvc.perform(post("/api/orders/changeStatus/7").contentType(MediaType.APPLICATION_JSON)
						.content(content))
				.andExpect(status().isBadRequest()));

		assertThat(body.get("status").asInt()).isEqualTo(400);
		assertThat(body.get("description").asText()).contains("expectedStatus");
		verify(orderService, never()).changeStatus(anyLong(), any(), any(), any(), any(), any());
	}

	@Test
	void changeExecutionStatusBindsTheOptionalPlannedEndingDate() throws Exception {
		when(orderService.changeExecutionStatus(anyLong(), any(), any(), any())).thenReturn(order());

		mvc.perform(put("/api/orders/changeExecutionStatus/7").contentType(MediaType.APPLICATION_JSON)
						.content("{\"executionStatus\":\"ACTIVE\",\"note\":\"\",\"plannedEndingDate\":\"2027-02-01\"}"))
				.andExpect(status().isOk());
		mvc.perform(put("/api/orders/changeExecutionStatus/7").contentType(MediaType.APPLICATION_JSON)
						.content("{\"executionStatus\":\"PAUSED\",\"note\":\"hold\"}"))
				.andExpect(status().isOk());

		verify(orderService).changeExecutionStatus(7L, OrderExecutionStatus.ACTIVE, "", LocalDate.parse("2027-02-01"));
		verify(orderService).changeExecutionStatus(7L, OrderExecutionStatus.PAUSED, "hold", null);
	}

	@Test
	void reactivateBindsThePlannedEndingDateBody() throws Exception {
		when(orderService.reactivateOrder(anyLong(), any())).thenReturn(order());

		mvc.perform(put("/api/orders/reactivate/7").contentType(MediaType.APPLICATION_JSON)
						.content("{\"plannedEndingDate\":\"2027-02-01\"}"))
				.andExpect(status().isOk());

		verify(orderService).reactivateOrder(7L, LocalDate.parse("2027-02-01"));
	}

	@Test
	void reactivateRejectionFromTheServiceIsA400() throws Exception {
		when(orderService.reactivateOrder(anyLong(), any()))
				.thenThrow(new IllegalArgumentException("plannedEndingDate is required to reactivate a paused order"));

		JsonNode body = json(mvc.perform(put("/api/orders/reactivate/7").contentType(MediaType.APPLICATION_JSON)
						.content("{}"))
				.andExpect(status().isBadRequest()));

		assertThat(body.get("status").asInt()).isEqualTo(400);
		assertThat(body.get("description").asText()).contains("plannedEndingDate");
	}

	@ParameterizedTest
	@CsvSource({
			"/api/orders/changeExecutionStatus/7, '{\"executionStatus\":'",
			"/api/orders/changeExecutionStatus/7, '{\"executionStatus\":\"ACTIVE\",\"plannedEndingDate\":\"not-a-date\"}'",
			"/api/orders/reactivate/7, '{\"plannedEndingDate\":\"not-a-date\"}'",
			"/api/orders/reactivate/7, 'not json'"
	})
	void unreadableOrMalformedBodiesAre400NotServerErrors(String url, String content) throws Exception {
		mvc.perform(put(url).contentType(MediaType.APPLICATION_JSON).content(content))
				.andExpect(status().isBadRequest());
	}

	@Test
	void fetchPageableOutOfRangePerPageIsA400() throws Exception {
		when(orderService.fetchPageable(any(), any(), any(), any(), any(), any(), any(), eq(101), eq(false)))
				.thenThrow(new IllegalArgumentException("perPage must be between 1 and 100"));

		mvc.perform(get("/api/orders/fetchPageable").param("page", "0").param("perPage", "101"))
				.andExpect(status().isBadRequest());
	}

	private static final Set<String> OVERVIEW_KEYS = Set.of("id", "name", "description", "plannedEndingDate",
			"deadlineStatus", "dateWhenMovedToDone", "status", "priority", "executionStatus", "amountLeftToPay",
			"postalCode", "postalService", "printFilesUrl", "extension", "customerOrder");

	private static OrderOverviewDto overview() {
		return new OrderOverviewDto(7L, "Dres", "10 kom", LocalDate.parse("2020-01-01"), OrderStatus.DESIGN,
				OrderPriority.HIGH, OrderExecutionStatus.ACTIVE, null, null, null, BigDecimal.TEN, BigDecimal.TEN,
				false, BigDecimal.ZERO, false, null, false);
	}

	@Test
	void fetchPageableRowsCarryTheDeadlineStatus() throws Exception {
		when(orderService.fetchPageable(any(), any(), any(), any(), any(), any(), any(), any(), eq(true)))
				.thenReturn(new PageableResponse<>(0, 10, 1, 1L, List.of(overview())));

		JsonNode row = json(mvc.perform(get("/api/orders/fetchPageable?page=0&perPage=10&deadlineOnly=true"))
				.andExpect(status().isOk())).get("data").get(0);

		assertThat(keys(row)).isEqualTo(OVERVIEW_KEYS);
		assertThat(row.get("deadlineStatus").asText()).isEqualTo("LATE");
	}

	@Test
	void aNonBooleanDeadlineOnlyIsA400() throws Exception {
		mvc.perform(get("/api/orders/fetchPageable?page=0&perPage=10&deadlineOnly=maybe"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void deadlineCountsAreLateAndAtRisk() throws Exception {
		when(orderService.deadlineCounts()).thenReturn(new DeadlineCountsDto(2, 3));

		JsonNode body = json(mvc.perform(get("/api/orders/deadlineCounts")).andExpect(status().isOk()));

		assertThat(body).isEqualTo(mapper.readTree("{\"late\":2,\"atRisk\":3}"));
	}

	@Test
	void aDeadlineNotificationHasADueDateAndNoActorNameOrHistory() throws Exception {
		NotificationDto late = notification();
		late.setType(NotificationType.ORDER_LATE);
		late.setActorType(NotificationActorType.SYSTEM);
		late.setActorName(null);
		late.setHistoryId(null);
		late.setDueDate(LocalDate.parse("2026-12-23"));
		when(notificationService.list(0, 20, false)).thenReturn(new PageableResponse<>(0, 20, 1, 1L, List.of(late)));

		JsonNode n = json(mvc.perform(get("/api/notifications")).andExpect(status().isOk())).get("data").get(0);

		assertThat(keys(n)).isEqualTo(NOTIFICATION_KEYS);
		assertThat(n.get("dueDate").asText()).isEqualTo("2026-12-23");
		assertThat(n.get("actorType").asText()).isEqualTo("SYSTEM");
		assertThat(n.get("actorName").isNull()).isTrue();
		assertThat(n.get("historyId").isNull()).isTrue();
	}

	@Test
	void payments() throws Exception {
		when(orderService.getPayments(7L)).thenReturn(List.of(payment()));

		JsonNode body = json(mvc.perform(get("/api/orders/payments/7")).andExpect(status().isOk()));

		assertThat(keys(body.get(0))).isEqualTo(PAYMENT_KEYS);
		assertThat(body.get(0).get("paymentDate").asText()).isEqualTo("2026-09-01");
	}

	@Test
	void addPayment() throws Exception {
		when(orderService.addPayment(eq(7L), any()))
				.thenReturn(new UpdatePaymentsResponse(List.of(payment()), new BigDecimal("12.50"), new BigDecimal("87.50")));

		JsonNode body = json(mvc.perform(post("/api/orders/addPayment/7").contentType(MediaType.APPLICATION_JSON)
				.content("{\"payer\":\"Marko\",\"amount\":12.5,\"paymentDate\":\"2026-09-01\",\"paymentMethod\":\"CASH\",\"note\":\"x\"}"))
				.andExpect(status().isOk()));

		ArgumentCaptor<PaymentRequestDto> captor = ArgumentCaptor.forClass(PaymentRequestDto.class);
		verify(orderService).addPayment(eq(7L), captor.capture());
		assertThat(captor.getValue().getAmount()).isEqualByComparingTo("12.5");
		assertThat(captor.getValue().getPaymentMethod()).isEqualTo(PaymentMethod.CASH);
		assertThat(keys(body)).isEqualTo(Set.of("payments", "amountPaid", "amountLeftToPay"));
		assertThat(keys(body.get("payments").get(0))).isEqualTo(PAYMENT_KEYS);
	}

	@Test
	void editPaymentBindsThePaymentTheFrontendSends() throws Exception {
		when(orderService.editPayment(eq(7L), any()))
				.thenReturn(new UpdatePaymentsResponse(List.of(payment()), BigDecimal.ONE, BigDecimal.ONE));

		mvc.perform(put("/api/orders/editPayment/7").contentType(MediaType.APPLICATION_JSON)
						.content("{\"id\":5,\"payer\":\"Marko\",\"amount\":20,\"paymentDate\":\"2026-09-02\",\"paymentMethod\":null}"))
				.andExpect(status().isOk());

		ArgumentCaptor<EditPaymentRequestDto> captor = ArgumentCaptor.forClass(EditPaymentRequestDto.class);
		verify(orderService).editPayment(eq(7L), captor.capture());
		assertThat(captor.getValue().getId()).isEqualTo(5L);
		assertThat(captor.getValue().getAmount()).isEqualByComparingTo("20");
		assertThat(captor.getValue().getPaymentDate()).isEqualTo(LocalDate.parse("2026-09-02"));
		assertThat(captor.getValue().getPaymentMethod()).isNull();
	}

	private static BannerResDto banner(Long id, String titleEn, String textEn) {
		Banner b = new Banner();
		b.setId(id);
		b.setTitle("Obaveštenje");
		b.setText("Tekst");
		b.setTitleEn(titleEn);
		b.setTextEn(textEn);
		BannerResDto dto = new BannerResDto(b);
		dto.setActivePages(List.of(PageType.HOME));
		return dto;
	}

	private final class BannerBody {
		private final com.fasterxml.jackson.databind.node.ObjectNode node = mapper.createObjectNode()
				.put("title", "T").put("text", "X").put("titleEn", "Notice").put("textEn", "Text");

		BannerBody with(String field, String value) {
			node.put(field, value);
			return this;
		}

		BannerBody without(String... fields) {
			node.remove(List.of(fields));
			return this;
		}

		String json() throws Exception {
			return mapper.writeValueAsString(node);
		}
	}

	private static void assertBannerShape(JsonNode banner, String titleEn, String textEn) {
		assertThat(keys(banner)).isEqualTo(BANNER_KEYS);
		if (titleEn == null) {
			assertThat(banner.get("titleEn").isNull()).isTrue();
		} else {
			assertThat(banner.get("titleEn").asText()).isEqualTo(titleEn);
		}
		if (textEn == null) {
			assertThat(banner.get("textEn").isNull()).isTrue();
		} else {
			assertThat(banner.get("textEn").asText()).isEqualTo(textEn);
		}
	}

	@Test
	void createBannerBindsTheEnglishFieldsAndReturnsThem() throws Exception {
		when(bannerService.createBanner(any())).thenReturn(banner(1L, "Notice", "We are open until 6pm"));

		JsonNode body = json(mvc.perform(post("/api/banners/create").contentType(MediaType.APPLICATION_JSON)
						.content("{\"title\":\"Obaveštenje\",\"text\":\"Radimo do 18h\",\"titleEn\":\"Notice\",\"textEn\":\"We are open until 6pm\"}"))
				.andExpect(status().isOk()));

		ArgumentCaptor<BannerReqDto> captor = ArgumentCaptor.forClass(BannerReqDto.class);
		verify(bannerService).createBanner(captor.capture());
		assertThat(captor.getValue().getTitle()).isEqualTo("Obaveštenje");
		assertThat(captor.getValue().getText()).isEqualTo("Radimo do 18h");
		assertThat(captor.getValue().getTitleEn()).isEqualTo("Notice");
		assertThat(captor.getValue().getTextEn()).isEqualTo("We are open until 6pm");
		assertBannerShape(body, "Notice", "We are open until 6pm");
	}

	@Test
	void createBannerWithoutEnglishFieldsReturnsExplicitNulls() throws Exception {
		when(bannerService.createBanner(any())).thenReturn(banner(1L, null, null));

		JsonNode body = json(mvc.perform(post("/api/banners/create").contentType(MediaType.APPLICATION_JSON)
						.content("{\"title\":\"Obaveštenje\",\"text\":\"Radimo do 18h\"}"))
				.andExpect(status().isOk()));

		ArgumentCaptor<BannerReqDto> captor = ArgumentCaptor.forClass(BannerReqDto.class);
		verify(bannerService).createBanner(captor.capture());
		assertThat(captor.getValue().getTitleEn()).isNull();
		assertThat(captor.getValue().getTextEn()).isNull();
		assertBannerShape(body, null, null);
	}

	@ParameterizedTest
	@CsvSource({"textEn, 1001", "titleEn, 256", "text, 1001", "title, 256"})
	void createBannerWithAnOverLimitFieldIs400AndNothingIsSaved(String field, int length) throws Exception {
		JsonNode body = json(mvc.perform(post("/api/banners/create").contentType(MediaType.APPLICATION_JSON)
						.content(new BannerBody().with(field, "a".repeat(length)).json()))
				.andExpect(status().isBadRequest()));

		assertThat(body.get("description").asText()).startsWith(field + ": ");
		verify(bannerService, never()).createBanner(any());
	}

	@Test
	void createBannerWithAnOverLimitValueThatWouldFitAfterTrimmingIs400() throws Exception {
		mvc.perform(post("/api/banners/create").contentType(MediaType.APPLICATION_JSON)
						.content(new BannerBody().with("titleEn", " " + "a".repeat(255)).json()))
				.andExpect(status().isBadRequest());

		verify(bannerService, never()).createBanner(any());
	}

	@Test
	void createBannerWithSeveralOverLimitFieldsListsEachOne() throws Exception {
		JsonNode body = json(mvc.perform(post("/api/banners/create").contentType(MediaType.APPLICATION_JSON)
						.content(new BannerBody().with("titleEn", "a".repeat(256)).with("textEn", "a".repeat(1001)).json()))
				.andExpect(status().isBadRequest()));

		assertThat(body.get("description").asText()).contains("titleEn: ", "textEn: ", "; ");
	}

	@ParameterizedTest
	@CsvSource({"textEn, 1001", "titleEn, 256", "text, 1001", "title, 256"})
	void editBannerWithAnOverLimitFieldIs400AndTheBannerIsUnchanged(String field, int length) throws Exception {
		JsonNode body = json(mvc.perform(put("/api/banners/edit/1").contentType(MediaType.APPLICATION_JSON)
						.content(new BannerBody().with(field, "a".repeat(length)).json()))
				.andExpect(status().isBadRequest()));

		assertThat(body.get("description").asText()).startsWith(field + ": ");
		verify(bannerService, never()).editBanner(anyLong(), any());
	}

	@Test
	void bannerValuesExactlyAtTheLimitAreAccepted() throws Exception {
		when(bannerService.createBanner(any())).thenReturn(banner(1L, null, null));
		String title = "t".repeat(255);
		String text = "x".repeat(1000);

		mvc.perform(post("/api/banners/create").contentType(MediaType.APPLICATION_JSON)
						.content(new BannerBody().with("title", title).with("titleEn", title)
								.with("text", text).with("textEn", text).json()))
				.andExpect(status().isOk());

		ArgumentCaptor<BannerReqDto> captor = ArgumentCaptor.forClass(BannerReqDto.class);
		verify(bannerService).createBanner(captor.capture());
		assertThat(captor.getValue().getTitle()).isEqualTo(title);
		assertThat(captor.getValue().getTitleEn()).isEqualTo(title);
		assertThat(captor.getValue().getText()).isEqualTo(text);
		assertThat(captor.getValue().getTextEn()).isEqualTo(text);
	}

	@Test
	void editBannerBindsTheEnglishFieldsAndReturnsThem() throws Exception {
		when(bannerService.editBanner(eq(1L), any())).thenReturn(banner(1L, "Notice", "Text"));

		JsonNode body = json(mvc.perform(put("/api/banners/edit/1").contentType(MediaType.APPLICATION_JSON)
						.content(new BannerBody().json()))
				.andExpect(status().isOk()));

		ArgumentCaptor<BannerReqDto> captor = ArgumentCaptor.forClass(BannerReqDto.class);
		verify(bannerService).editBanner(eq(1L), captor.capture());
		assertThat(captor.getValue().getTitleEn()).isEqualTo("Notice");
		assertThat(captor.getValue().getTextEn()).isEqualTo("Text");
		assertBannerShape(body, "Notice", "Text");
	}

	@Test
	void editBannerWithAbsentEnglishFieldsBindsThemAsNull() throws Exception {
		when(bannerService.editBanner(eq(1L), any())).thenReturn(banner(1L, null, null));

		JsonNode body = json(mvc.perform(put("/api/banners/edit/1").contentType(MediaType.APPLICATION_JSON)
						.content(new BannerBody().without("titleEn", "textEn").json()))
				.andExpect(status().isOk()));

		ArgumentCaptor<BannerReqDto> captor = ArgumentCaptor.forClass(BannerReqDto.class);
		verify(bannerService).editBanner(eq(1L), captor.capture());
		assertThat(captor.getValue().getTitleEn()).isNull();
		assertThat(captor.getValue().getTextEn()).isNull();
		assertBannerShape(body, null, null);
	}

	@Test
	void editingAnotherTenantsBannerIs403() throws Exception {
		when(bannerService.editBanner(eq(9L), any())).thenThrow(new AccessDeniedException("Cross-tenant access denied"));

		mvc.perform(put("/api/banners/edit/9").contentType(MediaType.APPLICATION_JSON)
						.content(new BannerBody().with("titleEn", "Hacked").json()))
				.andExpect(status().isForbidden());
	}

	@Test
	void getAllBannersIncludesTheEnglishFields() throws Exception {
		when(bannerService.getAll()).thenReturn(List.of(banner(1L, "Notice", "Text"), banner(2L, null, null)));

		JsonNode body = json(mvc.perform(get("/api/banners/getAll")).andExpect(status().isOk()));

		assertBannerShape(body.get(0), "Notice", "Text");
		assertBannerShape(body.get(1), null, null);
	}

	@Test
	void publishedBannerIncludesTheEnglishFields() throws Exception {
		when(bannerService.getPublished()).thenReturn(banner(1L, "Notice", "Text"));

		assertBannerShape(json(mvc.perform(get("/api/banners/published")).andExpect(status().isOk())), "Notice", "Text");
	}

	@Test
	void publicActiveBannerIncludesTheEnglishFields() throws Exception {
		when(bannerService.getActiveBanner("acme")).thenReturn(banner(1L, "Notice", "Text"));

		JsonNode body = json(mvc.perform(get("/api/banners/active/acme")).andExpect(status().isOk()));

		assertBannerShape(body, "Notice", "Text");
		assertThat(body.get("activePages").get(0).asText()).isEqualTo("HOME");
	}

	@Test
	void publishBannerReturnsTheEnglishFields() throws Exception {
		when(bannerService.publish(1L, List.of(PageType.HOME))).thenReturn(banner(1L, "Notice", "Text"));

		JsonNode body = json(mvc.perform(post("/api/banners/publish/1").contentType(MediaType.APPLICATION_JSON)
						.content("[\"HOME\"]"))
				.andExpect(status().isOk()));

		assertBannerShape(body, "Notice", "Text");
	}

	@Test
	void trackOrder() throws Exception {
		OrderTrackingDTO tracking = new OrderTrackingDTO();
		tracking.setId(7L);
		tracking.setContactInfo(contactInfo());
		when(orderService.getOrderByTrackingId("acme", "abc")).thenReturn(tracking);

		JsonNode body = json(mvc.perform(get("/api/orders/track/acme/abc")).andExpect(status().isOk()));

		assertThat(keys(body)).isEqualTo(Set.of("id", "trackingId", "name", "description", "plannedEndingDate",
				"lastUpdatedDate", "status", "legalEntity", "amountLeftToPay", "amountLeftToPayWithTax", "postalCode",
				"postalService", "extension", "contactInfo", "aliasIds", "dateWhenMovedToDone", "editable", "customerOrder",
				"customOrder", "executionStatus"));
		assertThat(body.get("dateWhenMovedToDone").isNull()).isTrue();
	}

	@Test
	void trackOrderSerializesCompletionDateAsIsoString() throws Exception {
		OrderTrackingDTO tracking = new OrderTrackingDTO();
		tracking.setId(7L);
		tracking.setDateWhenMovedToDone(LocalDateTime.of(2026, 11, 20, 14, 30));
		when(orderService.getOrderByTrackingId("acme", "abc")).thenReturn(tracking);

		JsonNode body = json(mvc.perform(get("/api/orders/track/acme/abc")).andExpect(status().isOk()));

		assertThat(body.get("dateWhenMovedToDone").asText()).isEqualTo("2026-11-20T14:30:00");
	}

	@Test
	void trackingAnUnknownOrderIsA404ProblemDetail() throws Exception {
		when(orderService.getOrderByTrackingId("acme", "nope")).thenThrow(new OrderNotFoundException("Order not found"));

		JsonNode body = json(mvc.perform(get("/api/orders/track/acme/nope")).andExpect(status().isNotFound()));

		assertThat(body.get("status").asInt()).isEqualTo(404);
		assertThat(body.get("description").asText()).isEqualTo("Order not found");
	}

	@Test
	void createOrderExtension() throws Exception {
		OrderExtensionDto created = new OrderExtensionDto();
		created.setId(7L);
		created.setTrackingId("abc");
		when(orderService.createExtension(eq("acme"), any())).thenReturn(created);

		JsonNode body = json(mvc.perform(post("/api/orderExtend/acme/create").contentType(MediaType.APPLICATION_JSON)
						.content("{\"name\":\"Dres\",\"description\":\"10 kom\",\"contactInfo\":{\"fullName\":\"Ana Anic\","
								+ "\"phoneNumber\":\"+381 60 123456\",\"address\":\"Ulica 1\",\"zipCode\":\"11000\",\"city\":\"Beograd\"}}"))
				.andExpect(status().isOk()));

		ArgumentCaptor<OrderExtensionReqDto> captor = ArgumentCaptor.forClass(OrderExtensionReqDto.class);
		verify(orderService).createExtension(eq("acme"), captor.capture());
		assertThat(captor.getValue().getContactInfo().getCity()).isEqualTo("Beograd");
		assertThat(keys(body)).isEqualTo(EXTENSION_KEYS);
	}

	private static final Set<String> EXTENSION_KEYS = Set.of("id", "name", "description", "status", "executionStatus",
			"trackingId", "statusHistory", "payments", "contactInfo", "extension", "aliasIds", "editable");

	@ParameterizedTest
	@ValueSource(strings = {"edit", "editContactInfo"})
	void publicExtensionSavesReturnTheExtensionShape(String path) throws Exception {
		OrderExtensionDto saved = new OrderExtensionDto();
		saved.setId(7L);
		saved.setEditable(true);
		when(orderService.editExtension(eq("acme"), eq("abc"), any())).thenReturn(saved);
		when(orderService.editContactInfo(eq("acme"), eq("abc"), any())).thenReturn(saved);
		String contact = mapper.writeValueAsString(contactInfo());
		String content = path.equals("edit")
				? "{\"name\":\"Dres\",\"description\":\"10 kom\",\"contactInfo\":" + contact + "}"
				: contact;

		JsonNode body = json(mvc.perform(put("/api/orderExtend/acme/" + path + "/abc")
				.contentType(MediaType.APPLICATION_JSON).content(content)).andExpect(status().isOk()));

		assertThat(keys(body)).isEqualTo(EXTENSION_KEYS);
		assertThat(body.get("editable").asBoolean()).isTrue();
	}

	@Test
	void tenantLogoIsServedAsAnImage() throws Exception {
		when(platformService.getTenantLogo("acme")).thenReturn(new TenantLogoDto(new byte[]{1, 2}, "image/png"));

		mvc.perform(get("/api/public/tenants/acme/logo"))
				.andExpect(status().isOk())
				.andExpect(header().string("Content-Type", "image/png"))
				.andExpect(header().string("Cache-Control", "public, max-age=60"));
	}

	private static final Set<String> NOTIFICATION_KEYS = Set.of("id", "type", "orderId", "orderName", "historyId",
			"actorType", "actorName", "fromStatus", "toStatus", "fromExecutionStatus", "executionStatus", "read",
			"createdAt", "customerName", "customerPhone", "dueDate");
	private static final Set<String> PAGE_KEYS = Set.of("page", "perPage", "total", "totalElements", "data");

	private static NotificationDto notification() {
		NotificationDto n = new NotificationDto();
		n.setId(11L);
		n.setType(NotificationType.STATUS_CHANGED);
		n.setOrderId(7L);
		n.setOrderName("Dres");
		n.setHistoryId(9L);
		n.setActorType(NotificationActorType.STAFF);
		n.setActorName("Ana Anic");
		n.setFromStatus(OrderStatus.DESIGN);
		n.setToStatus(OrderStatus.PRINT_READY);
		n.setRead(false);
		n.setCreatedAt(LocalDateTime.parse("2026-12-01T10:15:30"));
		return n;
	}

	@Test
	void notificationsListIsAPageOfNotifications() throws Exception {
		when(notificationService.list(0, 20, false)).thenReturn(new PageableResponse<>(0, 20, 1, 1L, List.of(notification())));

		JsonNode body = json(mvc.perform(get("/api/notifications")).andExpect(status().isOk()));

		assertThat(keys(body)).isEqualTo(PAGE_KEYS);
		JsonNode n = body.get("data").get(0);
		assertThat(keys(n)).isEqualTo(NOTIFICATION_KEYS);
		assertThat(n.get("type").asText()).isEqualTo("STATUS_CHANGED");
		assertThat(n.get("actorType").asText()).isEqualTo("STAFF");
		assertThat(n.get("fromStatus").asText()).isEqualTo("DESIGN");
		assertThat(n.get("toStatus").asText()).isEqualTo("PRINT_READY");
		assertThat(n.get("fromExecutionStatus").isNull()).isTrue();
		assertThat(n.get("read").isBoolean()).isTrue();
		assertThat(n.get("createdAt").asText()).isEqualTo("2026-12-01T10:15:30");
		assertThat(n.get("customerName").isNull()).isTrue();
		assertThat(n.get("customerPhone").isNull()).isTrue();
	}

	@Test
	void anExtensionRequestNotificationCarriesTheCustomerNameAndPhone() throws Exception {
		NotificationDto extension = notification();
		extension.setType(NotificationType.EXTENSION_REQUESTED);
		extension.setActorType(NotificationActorType.CUSTOMER);
		extension.setActorName(null);
		extension.setFromStatus(null);
		extension.setToStatus(null);
		extension.setCustomerName("Jane Doe");
		extension.setCustomerPhone("+381 64 123 4567");
		when(notificationService.list(0, 20, false)).thenReturn(new PageableResponse<>(0, 20, 1, 1L, List.of(extension)));

		JsonNode n = json(mvc.perform(get("/api/notifications")).andExpect(status().isOk())).get("data").get(0);

		assertThat(keys(n)).isEqualTo(NOTIFICATION_KEYS);
		assertThat(n.get("customerName").asText()).isEqualTo("Jane Doe");
		assertThat(n.get("customerPhone").asText()).isEqualTo("+381 64 123 4567");
	}

	@Test
	void notificationsListBindsPagingAndTheUnreadFilter() throws Exception {
		when(notificationService.list(2, 5, true)).thenReturn(new PageableResponse<>(2, 5, 0, 0L, List.of()));

		mvc.perform(get("/api/notifications?page=2&perPage=5&unreadOnly=true")).andExpect(status().isOk());

		verify(notificationService).list(2, 5, true);
	}

	@Test
	void notificationsListWithInvalidPagingIs400() throws Exception {
		when(notificationService.list(0, 0, false)).thenThrow(new IllegalArgumentException("perPage must be between 1 and 100"));

		mvc.perform(get("/api/notifications?perPage=0")).andExpect(status().isBadRequest());
	}

	@Test
	void unreadCountIsACountObject() throws Exception {
		when(notificationService.unreadCount()).thenReturn(new UnreadCountDto(2));

		JsonNode body = json(mvc.perform(get("/api/notifications/unread-count")).andExpect(status().isOk()));

		assertThat(keys(body)).isEqualTo(Set.of("count"));
		assertThat(body.get("count").asLong()).isEqualTo(2);
	}

	@ParameterizedTest
	@CsvSource({"true", "false"})
	void markReadBindsTheFlagAndIs204(boolean read) throws Exception {
		mvc.perform(patch("/api/notifications/11/read").contentType(MediaType.APPLICATION_JSON)
				.content("{\"read\":" + read + "}")).andExpect(status().isNoContent());

		verify(notificationService).setRead(11L, read);
	}

	@Test
	void markReadWithoutTheFlagIs400() throws Exception {
		mvc.perform(patch("/api/notifications/11/read").contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isBadRequest());

		verify(notificationService, never()).setRead(anyLong(), anyBoolean());
	}

	@Test
	void anotherUsersNotificationIsA404ProblemDetail() throws Exception {
		doThrow(new NotificationNotFoundException("Notification not found"))
				.when(notificationService).delete(12L);

		JsonNode body = json(mvc.perform(delete("/api/notifications/12")).andExpect(status().isNotFound()));

		assertThat(body.get("status").asInt()).isEqualTo(404);
	}

	@Test
	void readAllDeleteOneAndDeleteReadAre204() throws Exception {
		mvc.perform(post("/api/notifications/read-all")).andExpect(status().isNoContent());
		mvc.perform(delete("/api/notifications/11")).andExpect(status().isNoContent());
		mvc.perform(delete("/api/notifications?readOnly=true")).andExpect(status().isNoContent());

		verify(notificationService).markAllRead();
		verify(notificationService).delete(11L);
		verify(notificationService).deleteAll(true);
	}

	@Test
	void preferencesAreTypeEnabledPairs() throws Exception {
		when(notificationService.getPreferences()).thenReturn(List.of(
				new NotificationPreferenceDto(NotificationType.STATUS_CHANGED, true),
				new NotificationPreferenceDto(NotificationType.EXECUTION_STATUS_CHANGED, false)));

		JsonNode body = json(mvc.perform(get("/api/notifications/preferences")).andExpect(status().isOk()));

		assertThat(body).hasSize(2);
		assertThat(keys(body.get(0))).isEqualTo(Set.of("type", "enabled"));
		assertThat(body.get(1).get("type").asText()).isEqualTo("EXECUTION_STATUS_CHANGED");
		assertThat(body.get(1).get("enabled").asBoolean()).isFalse();
	}

	@Test
	void updatingPreferencesBindsTheListAndReturnsTheNewList() throws Exception {
		when(notificationService.updatePreferences(any())).thenReturn(List.of(
				new NotificationPreferenceDto(NotificationType.STATUS_CHANGED, false)));

		JsonNode body = json(mvc.perform(put("/api/notifications/preferences").contentType(MediaType.APPLICATION_JSON)
				.content("[{\"type\":\"STATUS_CHANGED\",\"enabled\":false}]")).andExpect(status().isOk()));

		ArgumentCaptor<List<NotificationPreferenceReqDto>> captor = ArgumentCaptor.captor();
		verify(notificationService).updatePreferences(captor.capture());
		assertThat(captor.getValue()).containsExactly(new NotificationPreferenceReqDto(NotificationType.STATUS_CHANGED, false));
		assertThat(keys(body.get(0))).isEqualTo(Set.of("type", "enabled"));
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"[{\"type\":\"STATUS_CHANGED\"}]",
			"[{\"enabled\":true}]",
			"[{\"type\":\"NOT_A_TYPE\",\"enabled\":true}]"})
	void updatingPreferencesWithAMissingFieldOrUnknownTypeIs400(String json) throws Exception {
		mvc.perform(put("/api/notifications/preferences").contentType(MediaType.APPLICATION_JSON).content(json))
				.andExpect(status().isBadRequest());

		verify(notificationService, never()).updatePreferences(any());
	}

	@Test
	void updatingAPreferenceTheUserCannotReceiveIs400() throws Exception {
		when(notificationService.updatePreferences(any()))
				.thenThrow(new IllegalArgumentException("Notification type EXTENSION_REQUESTED cannot be received by this user"));

		mvc.perform(put("/api/notifications/preferences").contentType(MediaType.APPLICATION_JSON)
				.content("[{\"type\":\"EXTENSION_REQUESTED\",\"enabled\":false}]")).andExpect(status().isBadRequest());
	}

	private static final Set<String> PAYMENTS_REPORT_KEYS = Set.of("page", "perPage", "total", "totalElements", "data",
			"currency", "totals");
	private static final Set<String> PAYMENT_REPORT_ROW_KEYS = Set.of("id", "orderId", "orderName", "trackingId",
			"payer", "amount", "paymentDate", "paymentMethod", "note", "orderExecutionStatus");
	private static final Set<String> PAYMENTS_TOTALS_KEYS = Set.of("overall", "count", "bankTotal", "byMethod");

	private static PaymentsReportDto paymentsReport() {
		Map<String, BigDecimal> byMethod = new LinkedHashMap<>();
		for (String key : List.of("ACCOUNT", "CASH", "ON_SHIP", "INVOICE", "UNSPECIFIED")) {
			byMethod.put(key, new BigDecimal("0.00"));
		}
		byMethod.put("INVOICE", new BigDecimal("30.00"));
		PaymentReportRowDto row = new PaymentReportRowDto(88L, 41L, "Hoodies", "a1b2c3d4", "Marko M",
				new BigDecimal("30.00"), LocalDate.parse("2026-09-12"), PaymentMethod.INVOICE, "n",
				OrderExecutionStatus.ARCHIVED);
		return new PaymentsReportDto(0, 50, 1, 1L, List.of(row), "RSD",
				new PaymentsTotalsDto(new BigDecimal("30.00"), 1, new BigDecimal("30.00"), byMethod));
	}

	@Test
	void paymentsReportRowsCarryTheOrderExecutionStatus() throws Exception {
		when(reportService.getPaymentsReport(any(), any(), any(), any(), any(), any(), any())).thenReturn(paymentsReport());

		JsonNode body = json(mvc.perform(get("/api/reports/payments?includeArchived=true")).andExpect(status().isOk()));

		assertThat(keys(body)).isEqualTo(PAYMENTS_REPORT_KEYS);
		assertThat(keys(body.get("totals"))).isEqualTo(PAYMENTS_TOTALS_KEYS);
		JsonNode row = body.get("data").get(0);
		assertThat(keys(row)).isEqualTo(PAYMENT_REPORT_ROW_KEYS);
		assertThat(row.get("orderExecutionStatus").asText()).isEqualTo("ARCHIVED");
		assertThat(row.get("paymentDate").asText()).isEqualTo("2026-09-12");
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"?includeArchived=true|true",
			"?includeArchived=TRUE|true",
			"?includeArchived=false|false",
			"|",
			"?includeArchived=|"})
	void paymentsReportBindsTheOptionalIncludeArchivedFlag(String query, Boolean expected) throws Exception {
		when(reportService.getPaymentsReport(any(), any(), any(), any(), any(), any(), any())).thenReturn(paymentsReport());

		mvc.perform(get("/api/reports/payments" + (query == null ? "" : query))).andExpect(status().isOk());

		verify(reportService).getPaymentsReport(null, null, null, null, null, null, expected);
	}

	@Test
	void paymentsReportBindsEveryFilterWithIncludeArchived() throws Exception {
		when(reportService.getPaymentsReport(any(), any(), any(), any(), any(), any(), any())).thenReturn(paymentsReport());

		mvc.perform(get("/api/reports/payments?includeArchived=true&methods=CASH&from=2026-09-12&to=2026-09-13"
				+ "&perPage=1&page=0&sort=asc")).andExpect(status().isOk());

		verify(reportService).getPaymentsReport(LocalDate.parse("2026-09-12"), LocalDate.parse("2026-09-13"), "CASH",
				0, 1, "asc", true);
	}

	@Test
	void aNonBooleanIncludeArchivedIsA400ProblemDetail() throws Exception {
		JsonNode body = json(mvc.perform(get("/api/reports/payments?includeArchived=maybe"))
				.andExpect(status().isBadRequest()));

		assertThat(body.get("status").asInt()).isEqualTo(400);
		assertThat(body.get("detail").asText()).isEqualTo("Invalid value for parameter 'includeArchived'");
		assertThat(body.get("description").asText()).isEqualTo("Invalid value for parameter 'includeArchived'");
		verify(reportService, never()).getPaymentsReport(any(), any(), any(), any(), any(), any(), any());
	}
}
