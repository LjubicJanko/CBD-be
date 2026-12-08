package cbd.order_tracker.service.impl;

import cbd.order_tracker.config.TenantContext;
import cbd.order_tracker.model.ContactInfo;
import cbd.order_tracker.model.Notification;
import cbd.order_tracker.model.NotificationActorType;
import cbd.order_tracker.model.NotificationType;
import cbd.order_tracker.model.OrderExecutionStatus;
import cbd.order_tracker.model.OrderRecord;
import cbd.order_tracker.model.OrderStatus;
import cbd.order_tracker.model.Privilege;
import cbd.order_tracker.model.Role;
import cbd.order_tracker.model.Tenant;
import cbd.order_tracker.model.User;
import cbd.order_tracker.repository.NotificationPreferenceRepository;
import cbd.order_tracker.repository.NotificationRepository;
import cbd.order_tracker.repository.OrderRepository;
import cbd.order_tracker.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Order change notifications: who receives which notification. Background: tenant "acme" has admins
 * "admin1" and "admin2" (company_admin), "maker" (manufacturer with move-to-printing, move-to-sewing,
 * move-to-ship-ready, move-to-shipped) and "mgr" (manager, no order privileges).
 */
class NotificationServiceImplRecipientsTest {

	private static final Long ACME_ID = 1L;
	private static final Long HISTORY_ID = 900L;

	private NotificationRepository notificationRepository;
	private NotificationPreferenceRepository preferenceRepository;
	private UserRepository userRepository;
	private NotificationServiceImpl service;

	private Tenant acme;
	private User admin1;
	private User admin2;
	private User maker;
	private User mgr;
	private final List<User> acmeUsers = new ArrayList<>();
	private OrderRecord jersey;

	@BeforeEach
	void setup() {
		notificationRepository = mock(NotificationRepository.class);
		preferenceRepository = mock(NotificationPreferenceRepository.class);
		userRepository = mock(UserRepository.class);
		service = new NotificationServiceImpl(notificationRepository, preferenceRepository, userRepository,
				mock(OrderRepository.class));

		acme = new Tenant("Acme", "acme");
		acme.setId(ACME_ID);
		admin1 = user(1, "Admin One", role("company_admin", "move-to-print-ready", "move-to-printing",
				"move-to-sewing", "move-to-ship-ready", "move-to-shipped", "move-to-done"));
		admin2 = user(2, "Admin Two", role("company_admin", "move-to-print-ready", "move-to-printing",
				"move-to-sewing", "move-to-ship-ready", "move-to-shipped", "move-to-done"));
		maker = user(3, "Maker", role("manufacturer", "move-to-printing", "move-to-sewing",
				"move-to-ship-ready", "move-to-shipped"));
		mgr = user(4, "Manager", role("manager", "attendance-check-in"));
		acmeUsers.addAll(List.of(admin1, admin2, maker, mgr));
		when(userRepository.findAllWithRolesAndPrivileges(ACME_ID)).thenAnswer(i -> acmeUsers);
		when(preferenceRepository.findDisabledUserIds(anyLong(), any())).thenReturn(List.of());

		jersey = new OrderRecord();
		jersey.setId(77L);
		jersey.setName("Jersey");
		jersey.setTenant(acme);
		jersey.setStatus(OrderStatus.DESIGN);
		jersey.setExecutionStatus(OrderExecutionStatus.ACTIVE);
		TenantContext.setTenantId(ACME_ID);
	}

	@AfterEach
	void cleanup() {
		TenantContext.clear();
		SecurityContextHolder.clearContext();
	}

	// ---------------------------------------------------------------- fixtures

	private User user(int id, String fullName, Role role) {
		User u = new User(fullName, fullName.toLowerCase().replace(' ', '.'), "pw");
		u.setId(id);
		u.setTenant(acme);
		u.setRoles(new HashSet<>(Set.of(role)));
		return u;
	}

	private static Role role(String name, String... privileges) {
		Role role = new Role(name);
		role.setPrivileges(Arrays.stream(privileges).map(Privilege::new).collect(Collectors.toSet()));
		return role;
	}

	private static void actingAs(User user) {
		SecurityContextHolder.getContext().setAuthentication(
				new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
	}

	private static void actingAsCustomer() {
		SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
				"key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));
	}

	@SuppressWarnings("unchecked")
	private List<Notification> saved() {
		ArgumentCaptor<List<Notification>> captor = ArgumentCaptor.forClass(List.class);
		verify(notificationRepository, atLeast(0)).saveAll(captor.capture());
		return captor.getAllValues().stream().flatMap(List::stream).toList();
	}

	private List<Notification> savedFor(User user) {
		return saved().stream().filter(n -> Objects.equals(n.getUserId(), user.getId())).toList();
	}

	private void moves(User actor, OrderStatus from, OrderStatus to) {
		actingAs(actor);
		jersey.setStatus(to);
		service.notifyStatusChanged(jersey, from, to, HISTORY_ID);
	}

	// ---------------------------------------------------------------- scenarios

	@Test
	void adminMovingStatusNotifiesOtherAdminsButNotThemselves() {
		moves(admin1, OrderStatus.PENDING, OrderStatus.DESIGN);

		List<Notification> forAdmin2 = savedFor(admin2);
		assertThat(forAdmin2).hasSize(1);
		Notification n = forAdmin2.get(0);
		assertThat(n.getType()).isEqualTo(NotificationType.STATUS_CHANGED);
		assertThat(n.getOrderId()).isEqualTo(77L);
		assertThat(n.getOrderName()).isEqualTo("Jersey");
		assertThat(n.getFromStatus()).isEqualTo(OrderStatus.PENDING);
		assertThat(n.getToStatus()).isEqualTo(OrderStatus.DESIGN);
		assertThat(n.getHistoryId()).isEqualTo(HISTORY_ID);
		assertThat(n.getTenantId()).isEqualTo(ACME_ID);
		assertThat(n.getActorType()).isEqualTo(NotificationActorType.STAFF);
		assertThat(n.getActorName()).isEqualTo("Admin One");
		assertThat(n.getReadAt()).isNull();
		assertThat(n.getCreatedAt()).isCloseTo(LocalDateTime.now(), within(5, java.time.temporal.ChronoUnit.SECONDS));
		assertThat(savedFor(admin1)).isEmpty();
	}

	@Test
	void nonAdminIsNotifiedAboutAdminMovesTouchingTheirStages() {
		moves(admin1, OrderStatus.DESIGN, OrderStatus.PRINT_READY);

		assertThat(savedFor(maker)).extracting(Notification::getType).containsExactly(NotificationType.STATUS_CHANGED);
	}

	@Test
	void nonAdminIsNotNotifiedAboutMovesOutsideTheirStages() {
		moves(admin1, OrderStatus.PENDING, OrderStatus.DESIGN);

		assertThat(savedFor(maker)).isEmpty();
	}

	@Test
	void nonAdminIsNotNotifiedAboutAMoveFromShippedToDone() {
		moves(admin1, OrderStatus.SHIPPED, OrderStatus.DONE);

		assertThat(savedFor(maker)).isEmpty();
		assertThat(savedFor(admin2)).hasSize(1);
	}

	@Test
	void movesOutOfANonAdminsStageNotifyThem() {
		moves(admin1, OrderStatus.SHIP_READY, OrderStatus.SHIPPED);

		assertThat(savedFor(maker)).extracting(Notification::getType).containsExactly(NotificationType.STATUS_CHANGED);
	}

	@Test
	void nonAdminChangesDoNotNotifyOtherNonAdmins() {
		User maker2 = user(5, "Maker Two", role("manufacturer", "move-to-printing", "move-to-sewing",
				"move-to-ship-ready", "move-to-shipped"));
		acmeUsers.add(maker2);

		moves(maker, OrderStatus.PRINTING, OrderStatus.SEWING);

		assertThat(savedFor(maker2)).isEmpty();
		assertThat(savedFor(maker)).isEmpty();
		assertThat(savedFor(admin1)).extracting(Notification::getType, Notification::getActorName)
				.containsExactly(tuple(NotificationType.STATUS_CHANGED, "Maker"));
		assertThat(savedFor(admin2)).extracting(Notification::getType, Notification::getActorName)
				.containsExactly(tuple(NotificationType.STATUS_CHANGED, "Maker"));
	}

	@Test
	void nonAdminExecutionStatusChangesDoNotNotifyOtherNonAdmins() {
		User maker2 = user(5, "Maker Two", role("manufacturer", "move-to-printing", "move-to-sewing",
				"move-to-ship-ready", "move-to-shipped"));
		acmeUsers.add(maker2);
		jersey.setStatus(OrderStatus.SEWING);
		actingAs(maker);

		service.notifyExecutionStatusChanged(jersey, OrderExecutionStatus.ACTIVE, OrderExecutionStatus.PAUSED, HISTORY_ID);
		service.notifyExecutionStatusChanged(jersey, OrderExecutionStatus.PAUSED, OrderExecutionStatus.CANCELED, HISTORY_ID);

		assertThat(savedFor(maker2)).isEmpty();
		assertThat(savedFor(maker)).isEmpty();
		for (User admin : List.of(admin1, admin2)) {
			assertThat(savedFor(admin)).extracting(Notification::getType, Notification::getExecutionStatus)
					.containsExactly(
							tuple(NotificationType.EXECUTION_STATUS_CHANGED, OrderExecutionStatus.PAUSED),
							tuple(NotificationType.EXECUTION_STATUS_CHANGED, OrderExecutionStatus.CANCELED));
		}
	}

	/** The privilege that moves an order out of each stage; DONE has none. */
	static Stream<Arguments> stageToMoveOutPrivilege() {
		return Stream.of(
				Arguments.of(OrderStatus.PENDING, "move-to-print-ready"),
				Arguments.of(OrderStatus.DESIGN, "move-to-print-ready"),
				Arguments.of(OrderStatus.PRINT_READY, "move-to-printing"),
				Arguments.of(OrderStatus.PRINTING, "move-to-sewing"),
				Arguments.of(OrderStatus.SEWING, "move-to-ship-ready"),
				Arguments.of(OrderStatus.SHIP_READY, "move-to-shipped"),
				Arguments.of(OrderStatus.SHIPPED, "move-to-done"));
	}

	@ParameterizedTest(name = "{1} acts on {0}")
	@MethodSource("stageToMoveOutPrivilege")
	void aUserHoldingOneMoveOutPrivilegeIsNotifiedOnlyInTheStagesItMovesOutOf(OrderStatus stage, String privilege) {
		User specialist = user(8, "Specialist", role("specialist", privilege));
		acmeUsers.add(specialist);
		Set<OrderStatus> expectedStages = stageToMoveOutPrivilege()
				.filter(a -> privilege.equals(a.get()[1]))
				.map(a -> (OrderStatus) a.get()[0])
				.collect(Collectors.toSet());
		assertThat(expectedStages).contains(stage);
		actingAs(admin1);

		for (OrderStatus current : OrderStatus.values()) {
			clearInvocations(notificationRepository);
			jersey.setStatus(current);

			service.notifyExecutionStatusChanged(jersey, OrderExecutionStatus.ACTIVE, OrderExecutionStatus.PAUSED, HISTORY_ID);

			assertThat(savedFor(specialist)).as("paused in %s", current)
					.hasSize(expectedStages.contains(current) ? 1 : 0);
		}
	}

	@Test
	void managerReceivesNothing() {
		moves(admin1, OrderStatus.PRINT_READY, OrderStatus.PRINTING);
		actingAs(admin1);
		service.notifyExecutionStatusChanged(jersey, OrderExecutionStatus.ACTIVE, OrderExecutionStatus.PAUSED, HISTORY_ID);
		service.notifyExtensionsCombined(jersey, HISTORY_ID);
		actingAsCustomer();
		service.notifyExtensionRequested(jersey, HISTORY_ID);

		assertThat(savedFor(mgr)).isEmpty();
	}

	@Test
	void executionStatusChangeInANonAdminsStage() {
		jersey.setStatus(OrderStatus.SEWING);
		actingAs(admin1);

		service.notifyExecutionStatusChanged(jersey, OrderExecutionStatus.ACTIVE, OrderExecutionStatus.PAUSED, HISTORY_ID);

		for (User recipient : List.of(maker, admin2)) {
			List<Notification> got = savedFor(recipient);
			assertThat(got).hasSize(1);
			assertThat(got.get(0).getType()).isEqualTo(NotificationType.EXECUTION_STATUS_CHANGED);
			assertThat(got.get(0).getFromExecutionStatus()).isEqualTo(OrderExecutionStatus.ACTIVE);
			assertThat(got.get(0).getExecutionStatus()).isEqualTo(OrderExecutionStatus.PAUSED);
			assertThat(got.get(0).getHistoryId()).isEqualTo(HISTORY_ID);
			assertThat(got.get(0).getFromStatus()).isNull();
			assertThat(got.get(0).getToStatus()).isNull();
		}
		assertThat(savedFor(admin1)).isEmpty();
	}

	@Test
	void executionStatusChangeOutsideANonAdminsStage() {
		jersey.setStatus(OrderStatus.DESIGN);
		actingAs(admin1);

		service.notifyExecutionStatusChanged(jersey, OrderExecutionStatus.ACTIVE, OrderExecutionStatus.CANCELED, HISTORY_ID);

		assertThat(savedFor(maker)).isEmpty();
		assertThat(savedFor(admin2)).hasSize(1);
	}

	@Test
	void customerExtensionRequestNotifiesAdminsOnlyByDefault() {
		jersey.setName("Jersey ext");
		jersey.setStatus(OrderStatus.PENDING);
		actingAsCustomer();

		service.notifyExtensionRequested(jersey, HISTORY_ID);

		for (User admin : List.of(admin1, admin2)) {
			List<Notification> got = savedFor(admin);
			assertThat(got).hasSize(1);
			assertThat(got.get(0).getType()).isEqualTo(NotificationType.EXTENSION_REQUESTED);
			assertThat(got.get(0).getActorType()).isEqualTo(NotificationActorType.CUSTOMER);
			assertThat(got.get(0).getActorName()).isNull();
			assertThat(got.get(0).getOrderName()).isEqualTo("Jersey ext");
			assertThat(got.get(0).getHistoryId()).isEqualTo(HISTORY_ID);
		}
		assertThat(savedFor(maker)).isEmpty();
	}

	@Test
	void extensionRequestReachesANonAdminWhoCanMoveToPrintReady() {
		User designer = user(6, "Designer", role("designer", "move-to-print-ready"));
		acmeUsers.add(designer);
		jersey.setStatus(OrderStatus.PENDING);
		actingAsCustomer();

		service.notifyExtensionRequested(jersey, HISTORY_ID);

		assertThat(savedFor(designer)).extracting(Notification::getType)
				.containsExactly(NotificationType.EXTENSION_REQUESTED);
	}

	@Test
	void combiningExtensionsNotifiesOtherAdmins() {
		jersey.setStatus(OrderStatus.PENDING);
		actingAs(admin1);

		service.notifyExtensionsCombined(jersey, HISTORY_ID);

		List<Notification> got = savedFor(admin2);
		assertThat(got).hasSize(1);
		assertThat(got.get(0).getType()).isEqualTo(NotificationType.EXTENSIONS_COMBINED);
		assertThat(got.get(0).getOrderId()).isEqualTo(77L);
		assertThat(got.get(0).getHistoryId()).isEqualTo(HISTORY_ID);
		assertThat(got.get(0).getActorName()).isEqualTo("Admin One");
		assertThat(savedFor(admin1)).isEmpty();
		// maker cannot act on PENDING/DESIGN
		assertThat(savedFor(maker)).isEmpty();
	}

	@Test
	void combiningExtensionsReachesANonAdminWhoCanMoveToPrintReadyOnlyWhenAnAdminCombines() {
		User designer = user(6, "Designer", role("designer", "move-to-print-ready"));
		acmeUsers.add(designer);

		actingAs(admin1);
		service.notifyExtensionsCombined(jersey, HISTORY_ID);
		assertThat(savedFor(designer)).hasSize(1);

		User designer2 = user(7, "Designer Two", role("designer", "move-to-print-ready"));
		acmeUsers.add(designer2);
		actingAs(designer2);
		service.notifyExtensionsCombined(jersey, HISTORY_ID);
		assertThat(savedFor(designer)).hasSize(1);
	}

	@Test
	void notificationsNeverCarryCustomerContactPricesOrPayments() throws Exception {
		ContactInfo contact = new ContactInfo();
		contact.setFullName("Petar Petrovic");
		contact.setPhoneNumber("+381 64 5550000");
		contact.setAddress("Knez Mihailova 1");
		contact.setZipCode("11000");
		contact.setCity("Beograd");
		jersey.setContactInfo(contact);
		jersey.setSalePrice(new BigDecimal("12345.67"));
		jersey.setAmountPaid(new BigDecimal("2345.67"));
		jersey.setStatus(OrderStatus.PENDING);
		actingAsCustomer();

		service.notifyExtensionRequested(jersey, HISTORY_ID);

		List<Notification> all = saved();
		assertThat(all).isNotEmpty();
		Set<String> forbidden = Set.of("Petar Petrovic", "+381 64 5550000", "Knez Mihailova 1", "11000", "Beograd",
				"12345.67", "2345.67");
		for (Notification n : all) {
			for (Field field : Notification.class.getDeclaredFields()) {
				field.setAccessible(true);
				Object value = field.get(n);
				if (value != null) {
					assertThat(forbidden).noneMatch(f -> String.valueOf(value).contains(f));
				}
			}
		}
		// the entity has no place for such data at all
		assertThat(Arrays.stream(Notification.class.getDeclaredFields()).map(Field::getName))
				.noneMatch(name -> name.matches("(?i).*(contact|phone|address|city|zip|price|paid|payment|amount).*"));
	}

	@Test
	void notificationsAreTenantIsolated() {
		Tenant other = new Tenant("Other", "other");
		other.setId(2L);
		User otherAdmin = user(50, "Other Admin", role("company_admin"));
		otherAdmin.setTenant(other);
		when(userRepository.findAllWithRolesAndPrivileges(2L)).thenReturn(List.of(otherAdmin));

		moves(admin1, OrderStatus.DESIGN, OrderStatus.PRINT_READY);

		verify(userRepository).findAllWithRolesAndPrivileges(ACME_ID);
		verify(userRepository, never()).findAllWithRolesAndPrivileges(2L);
		assertThat(savedFor(otherAdmin)).isEmpty();
		assertThat(saved()).allMatch(n -> ACME_ID.equals(n.getTenantId()));
	}

	@Test
	void superadminNeverReceives() {
		User root = user(99, "Root", role("company_admin"));
		root.setSuperadmin(true);
		acmeUsers.add(root);

		moves(admin1, OrderStatus.DESIGN, OrderStatus.PRINT_READY);

		assertThat(savedFor(root)).isEmpty();
	}

	@Test
	void disabledPreferenceSuppressesThatTypeOnly() {
		when(preferenceRepository.findDisabledUserIds(ACME_ID, NotificationType.STATUS_CHANGED)).thenReturn(List.of(2));

		moves(admin1, OrderStatus.DESIGN, OrderStatus.PRINT_READY);
		service.notifyExecutionStatusChanged(jersey, OrderExecutionStatus.ACTIVE, OrderExecutionStatus.PAUSED, HISTORY_ID);

		assertThat(savedFor(admin2)).extracting(Notification::getType)
				.containsExactly(NotificationType.EXECUTION_STATUS_CHANGED);
		verify(preferenceRepository).findDisabledUserIds(eq(ACME_ID), eq(NotificationType.STATUS_CHANGED));
	}

	@Test
	void anImpersonatingSuperadminCountsAsAnAdminActor() {
		User root = user(99, "Root", role("none"));
		root.setSuperadmin(true);
		root.setTenant(null);
		TenantContext.setSuperadmin(true);

		moves(root, OrderStatus.DESIGN, OrderStatus.PRINT_READY);

		assertThat(savedFor(maker)).hasSize(1);
		assertThat(savedFor(admin1)).extracting(Notification::getActorName).containsExactly("Root");
	}

	@Test
	void noRecipientsMeansNothingIsSaved() {
		acmeUsers.clear();
		acmeUsers.add(admin1);

		moves(admin1, OrderStatus.DESIGN, OrderStatus.PRINT_READY);

		verify(notificationRepository, never()).saveAll(any());
	}
}
