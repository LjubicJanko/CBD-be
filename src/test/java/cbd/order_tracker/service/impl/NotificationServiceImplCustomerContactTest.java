package cbd.order_tracker.service.impl;

import cbd.order_tracker.config.TenantContext;
import cbd.order_tracker.model.Notification;
import cbd.order_tracker.model.NotificationActorType;
import cbd.order_tracker.model.NotificationType;
import cbd.order_tracker.model.Privilege;
import cbd.order_tracker.model.Role;
import cbd.order_tracker.model.Tenant;
import cbd.order_tracker.model.User;
import cbd.order_tracker.model.dto.response.NotificationDto;
import cbd.order_tracker.repository.NotificationPreferenceRepository;
import cbd.order_tracker.repository.NotificationRepository;
import cbd.order_tracker.repository.OrderRepository;
import cbd.order_tracker.repository.OrderRepository.CustomerContactView;
import cbd.order_tracker.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Customer contact on extension-request notifications: company admins see the customer's name and
 * phone, read live from the order in one tenant-scoped query per page; everyone else sees nulls.
 */
class NotificationServiceImplCustomerContactTest {

	private static final Long ACME_ID = 1L;

	private NotificationRepository notificationRepository;
	private OrderRepository orderRepository;
	private NotificationServiceImpl service;
	private User admin1;
	private User designer;

	private record Contact(Long id, String fullName, String phoneNumber) implements CustomerContactView {
		@Override
		public Long getId() {
			return id;
		}

		@Override
		public String getFullName() {
			return fullName;
		}

		@Override
		public String getPhoneNumber() {
			return phoneNumber;
		}
	}

	@BeforeEach
	void setup() {
		notificationRepository = mock(NotificationRepository.class);
		orderRepository = mock(OrderRepository.class);
		service = new NotificationServiceImpl(notificationRepository, mock(NotificationPreferenceRepository.class),
				mock(UserRepository.class), orderRepository);
		Tenant acme = new Tenant("Acme", "acme");
		acme.setId(ACME_ID);
		admin1 = user(1, "Admin One", acme, role("company_admin"));
		designer = user(5, "Designer", acme, role("designer", "move-to-print-ready"));
		TenantContext.setSuperadmin(false);
		TenantContext.setTenantId(ACME_ID);
	}

	@AfterEach
	void cleanup() {
		TenantContext.clear();
		SecurityContextHolder.clearContext();
	}

	private static User user(int id, String fullName, Tenant tenant, Role role) {
		User u = new User(fullName, fullName.toLowerCase().replace(' ', '.'), "pw");
		u.setId(id);
		u.setTenant(tenant);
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

	private static Notification notification(long id, NotificationType type, Long orderId) {
		Notification n = new Notification();
		n.setId(id);
		n.setTenantId(ACME_ID);
		n.setUserId(1);
		n.setType(type);
		n.setOrderId(orderId);
		n.setOrderName("Order " + orderId);
		n.setActorType(type == NotificationType.EXTENSION_REQUESTED ? NotificationActorType.CUSTOMER : NotificationActorType.STAFF);
		n.setCreatedAt(LocalDateTime.now().minusMinutes(id));
		return n;
	}

	private void page(Notification... notifications) {
		when(notificationRepository.findForUser(eq(ACME_ID), any(), anyBoolean(), any(Pageable.class)))
				.thenReturn(new PageImpl<>(List.of(notifications)));
	}

	private void contacts(Contact... contacts) {
		when(orderRepository.findCustomerContacts(eq(ACME_ID), anyCollection())).thenReturn(List.of(contacts));
	}

	private List<NotificationDto> list() {
		return service.list(0, 20, false).data;
	}

	@SuppressWarnings("unchecked")
	private Collection<Long> queriedOrderIds() {
		ArgumentCaptor<Collection<Long>> ids = ArgumentCaptor.forClass(Collection.class);
		verify(orderRepository).findCustomerContacts(eq(ACME_ID), ids.capture());
		return ids.getValue();
	}

	@Test
	void adminSeesCustomerNameAndPhone() {
		actingAs(admin1);
		page(notification(1, NotificationType.EXTENSION_REQUESTED, 50L));
		contacts(new Contact(50L, "Jane Doe", "+381 64 123 4567"));

		NotificationDto dto = list().get(0);

		assertThat(dto.getCustomerName()).isEqualTo("Jane Doe");
		assertThat(dto.getCustomerPhone()).isEqualTo("+381 64 123 4567");
		assertThat(queriedOrderIds()).containsExactly(50L);
	}

	@Test
	void nonAdminRecipientNeverSeesContact() {
		actingAs(designer);
		page(notification(1, NotificationType.EXTENSION_REQUESTED, 50L));
		contacts(new Contact(50L, "Jane Doe", "+381 64 123 4567"));

		NotificationDto dto = list().get(0);

		assertThat(dto.getCustomerName()).isNull();
		assertThat(dto.getCustomerPhone()).isNull();
		verifyNoInteractions(orderRepository);
	}

	@Test
	void contactEditsAreReflected() {
		actingAs(admin1);
		page(notification(1, NotificationType.EXTENSION_REQUESTED, 50L));
		contacts(new Contact(50L, "Jane Doe", "+381 64 123 4567"));
		assertThat(list().get(0).getCustomerName()).isEqualTo("Jane Doe");

		contacts(new Contact(50L, "Jane Smith", "+381 64 123 4567"));

		assertThat(list().get(0).getCustomerName()).isEqualTo("Jane Smith");
	}

	@Test
	void blankValuesBecomeNullAndValuesAreTrimmed() {
		actingAs(admin1);
		page(notification(1, NotificationType.EXTENSION_REQUESTED, 50L),
				notification(2, NotificationType.EXTENSION_REQUESTED, 51L),
				notification(3, NotificationType.EXTENSION_REQUESTED, 52L));
		contacts(new Contact(50L, "   ", ""),
				new Contact(51L, null, null),
				new Contact(52L, "  Jane Doe ", "\t+381 64 123 4567  "));

		List<NotificationDto> dtos = list();

		assertThat(dtos.get(0).getCustomerName()).isNull();
		assertThat(dtos.get(0).getCustomerPhone()).isNull();
		assertThat(dtos.get(1).getCustomerName()).isNull();
		assertThat(dtos.get(1).getCustomerPhone()).isNull();
		assertThat(dtos.get(2).getCustomerName()).isEqualTo("Jane Doe");
		assertThat(dtos.get(2).getCustomerPhone()).isEqualTo("+381 64 123 4567");
	}

	@Test
	void missingOrderYieldsNulls() {
		actingAs(admin1);
		page(notification(1, NotificationType.EXTENSION_REQUESTED, 50L),
				notification(2, NotificationType.EXTENSION_REQUESTED, 404L));
		contacts(new Contact(50L, "Jane Doe", "+381 64 123 4567"));

		List<NotificationDto> dtos = list();

		assertThat(dtos.get(0).getCustomerName()).isEqualTo("Jane Doe");
		assertThat(dtos.get(1).getCustomerName()).isNull();
		assertThat(dtos.get(1).getCustomerPhone()).isNull();
	}

	@Test
	void otherTypesHaveNoContact() {
		actingAs(admin1);
		page(notification(1, NotificationType.STATUS_CHANGED, 50L),
				notification(2, NotificationType.EXECUTION_STATUS_CHANGED, 50L),
				notification(3, NotificationType.EXTENSIONS_COMBINED, 50L));
		contacts(new Contact(50L, "Jane Doe", "+381 64 123 4567"));

		List<NotificationDto> dtos = list();

		assertThat(dtos).allSatisfy(dto -> {
			assertThat(dto.getCustomerName()).isNull();
			assertThat(dto.getCustomerPhone()).isNull();
		});
		verifyNoInteractions(orderRepository);
	}

	@Test
	void otherTypesOnAMixedPageAreNotLookedUpNorFilled() {
		actingAs(admin1);
		page(notification(1, NotificationType.EXTENSION_REQUESTED, 50L),
				notification(2, NotificationType.STATUS_CHANGED, 60L),
				notification(3, NotificationType.EXTENSIONS_COMBINED, 50L));
		contacts(new Contact(50L, "Jane Doe", "+381 64 123 4567"), new Contact(60L, "John Roe", "+381 60 000"));

		List<NotificationDto> dtos = list();

		assertThat(queriedOrderIds()).containsExactly(50L);
		assertThat(dtos.get(0).getCustomerName()).isEqualTo("Jane Doe");
		assertThat(dtos.get(1).getCustomerName()).isNull();
		assertThat(dtos.get(1).getCustomerPhone()).isNull();
		assertThat(dtos.get(2).getCustomerName()).isNull();
		assertThat(dtos.get(2).getCustomerPhone()).isNull();
	}

	@Test
	void oneQueryPerPage() {
		actingAs(admin1);
		List<Notification> rows = new ArrayList<>();
		List<Contact> stored = new ArrayList<>();
		for (int i = 0; i < 20; i++) {
			rows.add(notification(i + 1, NotificationType.EXTENSION_REQUESTED, 100L + i));
			stored.add(new Contact(100L + i, "Customer " + i, "+381 " + i));
		}
		page(rows.toArray(Notification[]::new));
		contacts(stored.toArray(Contact[]::new));

		List<NotificationDto> dtos = list();

		verify(orderRepository, times(1)).findCustomerContacts(eq(ACME_ID), anyCollection());
		assertThat(queriedOrderIds()).hasSize(20);
		for (int i = 0; i < 20; i++) {
			assertThat(dtos.get(i).getCustomerName()).isEqualTo("Customer " + i);
		}
	}

	@Test
	void theLookupIsScopedToTheViewersTenant() {
		actingAs(admin1);
		page(notification(1, NotificationType.EXTENSION_REQUESTED, 50L));
		// the order belongs to another tenant, so the tenant-scoped query returns nothing for it
		when(orderRepository.findCustomerContacts(eq(ACME_ID), anyCollection())).thenReturn(List.of());
		when(orderRepository.findCustomerContacts(eq(2L), anyCollection()))
				.thenReturn(List.of(new Contact(50L, "Other Tenant", "+381 99")));

		NotificationDto dto = list().get(0);

		assertThat(dto.getCustomerName()).isNull();
		assertThat(dto.getCustomerPhone()).isNull();
		verify(orderRepository).findCustomerContacts(eq(ACME_ID), anyCollection());
	}
}
