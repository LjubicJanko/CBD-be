package cbd.order_tracker.service.impl;

import cbd.order_tracker.config.TenantContext;
import cbd.order_tracker.exceptions.NotificationNotFoundException;
import cbd.order_tracker.model.Notification;
import cbd.order_tracker.model.NotificationActorType;
import cbd.order_tracker.model.NotificationPreference;
import cbd.order_tracker.model.NotificationType;
import cbd.order_tracker.model.OrderStatus;
import cbd.order_tracker.model.Privilege;
import cbd.order_tracker.model.Role;
import cbd.order_tracker.model.Tenant;
import cbd.order_tracker.model.User;
import cbd.order_tracker.model.dto.request.NotificationPreferenceReqDto;
import cbd.order_tracker.model.dto.response.NotificationDto;
import cbd.order_tracker.model.dto.response.NotificationPreferenceDto;
import cbd.order_tracker.model.dto.response.PageableResponse;
import cbd.order_tracker.repository.NotificationPreferenceRepository;
import cbd.order_tracker.repository.NotificationRepository;
import cbd.order_tracker.repository.OrderRepository;
import cbd.order_tracker.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Order change notifications: the current user's list, unread count, read flags, deletes,
 * preferences and retention. The user and tenant always come from the security context.
 */
class NotificationServiceImplUserApiTest {

	private static final Long ACME_ID = 1L;

	private NotificationRepository notificationRepository;
	private NotificationPreferenceRepository preferenceRepository;
	private NotificationServiceImpl service;
	private Tenant acme;
	private User admin1;
	private User admin2;
	private User maker;
	private User mgr;

	@BeforeEach
	void setup() {
		notificationRepository = mock(NotificationRepository.class);
		preferenceRepository = mock(NotificationPreferenceRepository.class);
		service = new NotificationServiceImpl(notificationRepository, preferenceRepository, mock(UserRepository.class),
				mock(OrderRepository.class));
		acme = new Tenant("Acme", "acme");
		acme.setId(ACME_ID);
		admin1 = user(1, "Admin One", role("company_admin", "order-create"));
		admin2 = user(2, "Admin Two", role("company_admin"));
		maker = user(3, "Maker", role("manufacturer", "move-to-printing", "move-to-sewing",
				"move-to-ship-ready", "move-to-shipped", "order-pause"));
		mgr = user(4, "Manager", role("manager", "attendance-check-in", "attendance-view-all"));
		TenantContext.setSuperadmin(false);
		TenantContext.setTenantId(ACME_ID);
		when(notificationRepository.save(any(Notification.class))).thenAnswer(i -> i.getArgument(0));
	}

	@AfterEach
	void cleanup() {
		TenantContext.clear();
		SecurityContextHolder.clearContext();
	}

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

	private void actingAsSuperadminWithoutTenant() {
		User root = new User("Root", "root", "pw");
		root.setId(99);
		root.setSuperadmin(true);
		actingAs(root);
		TenantContext.clear();
		TenantContext.setSuperadmin(true);
	}

	private static Notification notification(long id, Integer userId, LocalDateTime createdAt, LocalDateTime readAt) {
		Notification n = new Notification();
		n.setId(id);
		n.setTenantId(ACME_ID);
		n.setUserId(userId);
		n.setType(NotificationType.STATUS_CHANGED);
		n.setOrderId(77L);
		n.setOrderName("Jersey");
		n.setHistoryId(900L + id);
		n.setActorType(NotificationActorType.STAFF);
		n.setActorName("Admin One");
		n.setFromStatus(OrderStatus.DESIGN);
		n.setToStatus(OrderStatus.PRINT_READY);
		n.setCreatedAt(createdAt);
		n.setReadAt(readAt);
		return n;
	}

	// ---------------------------------------------------------------- preferences

	@Test
	void preferencesListOnlyReceivableTypes() {
		actingAs(admin1);
		assertThat(service.getPreferences()).extracting(NotificationPreferenceDto::getType, NotificationPreferenceDto::isEnabled)
				.containsExactly(
						tuple(NotificationType.EXTENSION_REQUESTED, true),
						tuple(NotificationType.STATUS_CHANGED, true),
						tuple(NotificationType.EXECUTION_STATUS_CHANGED, true),
						tuple(NotificationType.EXTENSIONS_COMBINED, true));

		actingAs(maker);
		assertThat(service.getPreferences()).extracting(NotificationPreferenceDto::getType)
				.containsExactly(NotificationType.STATUS_CHANGED, NotificationType.EXECUTION_STATUS_CHANGED);

		actingAs(mgr);
		assertThat(service.getPreferences()).isEmpty();
	}

	@Test
	void aNonAdminWhoCanMoveToPrintReadyCanReceiveEveryType() {
		actingAs(user(6, "Designer", role("designer", "move-to-print-ready")));

		assertThat(service.getPreferences()).extracting(NotificationPreferenceDto::getType)
				.containsExactly(NotificationType.values());
	}

	@Test
	void preferencesReflectStoredSwitches() {
		actingAs(admin2);
		when(preferenceRepository.findByUserId(2)).thenReturn(List.of(
				new NotificationPreference(2, NotificationType.STATUS_CHANGED, false)));

		assertThat(service.getPreferences()).extracting(NotificationPreferenceDto::getType, NotificationPreferenceDto::isEnabled)
				.contains(tuple(NotificationType.STATUS_CHANGED, false), tuple(NotificationType.EXTENSION_REQUESTED, true));
	}

	@Test
	@SuppressWarnings("unchecked")
	void updatingPreferencesStoresThemForTheCurrentUserAndReturnsTheList() {
		actingAs(admin2);
		when(preferenceRepository.findByUserId(2)).thenReturn(List.of(
				new NotificationPreference(2, NotificationType.STATUS_CHANGED, false)));

		List<NotificationPreferenceDto> result = service.updatePreferences(
				List.of(new NotificationPreferenceReqDto(NotificationType.STATUS_CHANGED, false)));

		ArgumentCaptor<List<NotificationPreference>> captor = ArgumentCaptor.forClass(List.class);
		verify(preferenceRepository).saveAll(captor.capture());
		assertThat(captor.getValue()).extracting(NotificationPreference::getUserId, NotificationPreference::getType,
				NotificationPreference::isEnabled).containsExactly(tuple(2, NotificationType.STATUS_CHANGED, false));
		assertThat(result).hasSize(4).contains(new NotificationPreferenceDto(NotificationType.STATUS_CHANGED, false));
	}

	@Test
	void updatingAPreferenceTheUserCannotReceiveIsRejected() {
		actingAs(maker);

		assertThatThrownBy(() -> service.updatePreferences(
				List.of(new NotificationPreferenceReqDto(NotificationType.EXTENSION_REQUESTED, false))))
				.isInstanceOf(IllegalArgumentException.class);
		verify(preferenceRepository, never()).saveAll(any());
	}

	@Test
	void aPreferenceWithoutTypeOrEnabledIsRejected() {
		actingAs(admin1);

		assertThatThrownBy(() -> service.updatePreferences(
				List.of(new NotificationPreferenceReqDto(NotificationType.STATUS_CHANGED, null))))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.updatePreferences(
				List.of(new NotificationPreferenceReqDto(null, true))))
				.isInstanceOf(IllegalArgumentException.class);
		verify(preferenceRepository, never()).saveAll(any());
	}

	// ---------------------------------------------------------------- listing

	@Test
	void listingIsNewestFirstPagedAndFilterableByUnread() {
		actingAs(admin2);
		LocalDateTime t = LocalDateTime.of(2026, 12, 1, 10, 0);
		List<Notification> unread = List.of(notification(3, 2, t.plusMinutes(2), null), notification(1, 2, t, null));
		when(notificationRepository.findForUser(eq(ACME_ID), eq(2), eq(true), any(Pageable.class)))
				.thenAnswer(i -> new PageImpl<>(unread, i.getArgument(3), 2));

		PageableResponse<NotificationDto> page = service.list(0, 20, true);

		ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
		verify(notificationRepository).findForUser(eq(ACME_ID), eq(2), eq(true), pageable.capture());
		assertThat(pageable.getValue().getPageNumber()).isZero();
		assertThat(pageable.getValue().getPageSize()).isEqualTo(20);
		assertThat(pageable.getValue().getSort())
				.isEqualTo(Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id")));
		assertThat(page.page).isZero();
		assertThat(page.perPage).isEqualTo(20);
		assertThat(page.total).isEqualTo(1);
		assertThat(page.totalElements).isEqualTo(2L);
		assertThat(page.data).extracting(NotificationDto::getId).containsExactly(3L, 1L);
		assertThat(page.data).allMatch(n -> !n.isRead());
		NotificationDto first = page.data.get(0);
		assertThat(first.getType()).isEqualTo(NotificationType.STATUS_CHANGED);
		assertThat(first.getOrderId()).isEqualTo(77L);
		assertThat(first.getOrderName()).isEqualTo("Jersey");
		assertThat(first.getHistoryId()).isEqualTo(903L);
		assertThat(first.getActorType()).isEqualTo(NotificationActorType.STAFF);
		assertThat(first.getActorName()).isEqualTo("Admin One");
		assertThat(first.getFromStatus()).isEqualTo(OrderStatus.DESIGN);
		assertThat(first.getToStatus()).isEqualTo(OrderStatus.PRINT_READY);
		assertThat(first.getCreatedAt()).isEqualTo(t.plusMinutes(2));
	}

	@Test
	void aReadNotificationIsListedAsRead() {
		actingAs(admin2);
		when(notificationRepository.findForUser(eq(ACME_ID), eq(2), eq(false), any(Pageable.class)))
				.thenAnswer(i -> new PageImpl<>(List.of(notification(1, 2, LocalDateTime.now(), LocalDateTime.now())),
						i.getArgument(3), 1));

		assertThat(service.list(0, 20, false).data.get(0).isRead()).isTrue();
	}

	@ParameterizedTest
	@ValueSource(ints = {0, -1, 101})
	void invalidPerPageIsRejected(int perPage) {
		actingAs(admin2);

		assertThatThrownBy(() -> service.list(0, perPage, false)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void negativePageIsRejected() {
		actingAs(admin2);

		assertThatThrownBy(() -> service.list(-1, 20, false)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void perPageAtTheBoundsIsAccepted() {
		actingAs(admin2);
		when(notificationRepository.findForUser(anyLong(), any(), anyBoolean(), any(Pageable.class)))
				.thenAnswer(i -> new PageImpl<>(List.of(), i.getArgument(3), 0));

		assertThat(service.list(0, 1, false).perPage).isEqualTo(1);
		assertThat(service.list(0, 100, false).perPage).isEqualTo(100);
	}

	@Test
	void unreadCount() {
		actingAs(admin2);
		when(notificationRepository.countUnread(ACME_ID, 2)).thenReturn(2L);

		assertThat(service.unreadCount().getCount()).isEqualTo(2L);
	}

	// ---------------------------------------------------------------- read flags + deletes

	@Test
	void markReadAndUnread() {
		actingAs(admin2);
		Notification n = notification(1, 2, LocalDateTime.now(), null);
		when(notificationRepository.findOwned(1L, ACME_ID, 2)).thenReturn(Optional.of(n));

		service.setRead(1L, true);
		assertThat(n.getReadAt()).isCloseTo(LocalDateTime.now(), within(5, ChronoUnit.SECONDS));
		LocalDateTime firstRead = n.getReadAt();

		service.setRead(1L, true);
		assertThat(n.getReadAt()).isEqualTo(firstRead);

		service.setRead(1L, false);
		assertThat(n.getReadAt()).isNull();
	}

	@Test
	void markAllRead() {
		actingAs(admin2);

		service.markAllRead();

		ArgumentCaptor<LocalDateTime> at = ArgumentCaptor.forClass(LocalDateTime.class);
		verify(notificationRepository).updateAllUnreadAsRead(eq(ACME_ID), eq(2), at.capture());
		assertThat(at.getValue()).isCloseTo(LocalDateTime.now(), within(5, ChronoUnit.SECONDS));
	}

	@Test
	void deleteOneAndDeleteAllRead() {
		actingAs(admin2);
		Notification n = notification(1, 2, LocalDateTime.now(), null);
		when(notificationRepository.findOwned(1L, ACME_ID, 2)).thenReturn(Optional.of(n));

		service.delete(1L);
		verify(notificationRepository).delete(n);

		service.deleteAll(true);
		verify(notificationRepository).deleteAllRead(ACME_ID, 2);
	}

	@Test
	void deletingAllWithoutReadOnlyIsRejected() {
		actingAs(admin2);

		assertThatThrownBy(() -> service.deleteAll(false)).isInstanceOf(IllegalArgumentException.class);
		verify(notificationRepository, never()).deleteAllRead(anyLong(), any());
	}

	@Test
	void anotherUsersNotificationIsNotFound() {
		actingAs(admin1);
		when(notificationRepository.findOwned(1L, ACME_ID, 1)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.setRead(1L, true)).isInstanceOf(NotificationNotFoundException.class);
		assertThatThrownBy(() -> service.delete(1L)).isInstanceOf(NotificationNotFoundException.class);
		verify(notificationRepository, never()).save(any());
		verify(notificationRepository, never()).delete(any());
	}

	// ---------------------------------------------------------------- superadmin

	@Test
	void superadminWithoutTenantGetsNothing() {
		actingAsSuperadminWithoutTenant();

		PageableResponse<NotificationDto> page = service.list(0, 20, false);
		assertThat(page.data).isEmpty();
		assertThat(page.totalElements).isZero();
		assertThat(page.total).isZero();
		assertThat(service.unreadCount().getCount()).isZero();
		assertThat(service.getPreferences()).isEmpty();
		service.markAllRead();
		service.deleteAll(true);
		assertThatThrownBy(() -> service.setRead(1L, true)).isInstanceOf(NotificationNotFoundException.class);
		assertThatThrownBy(() -> service.updatePreferences(
				List.of(new NotificationPreferenceReqDto(NotificationType.STATUS_CHANGED, false))))
				.isInstanceOf(IllegalArgumentException.class);
		assertThat(service.updatePreferences(List.of())).isEmpty();
		verifyNoInteractions(notificationRepository, preferenceRepository);
	}

	@Test
	void superadminImpersonatingATenantGetsNothingEither() {
		actingAsSuperadminWithoutTenant();
		TenantContext.setTenantId(ACME_ID);

		assertThat(service.list(0, 20, false).data).isEmpty();
		assertThat(service.unreadCount().getCount()).isZero();
		assertThat(service.getPreferences()).isEmpty();
		verifyNoInteractions(notificationRepository, preferenceRepository);
	}

	// ---------------------------------------------------------------- retention

	@Test
	void purgeRemovesNotificationsOlderThan30Days() {
		when(notificationRepository.deleteCreatedBefore(any())).thenReturn(4);

		assertThat(service.purgeExpired()).isEqualTo(4);

		ArgumentCaptor<LocalDateTime> threshold = ArgumentCaptor.forClass(LocalDateTime.class);
		verify(notificationRepository).deleteCreatedBefore(threshold.capture());
		assertThat(threshold.getValue()).isCloseTo(LocalDateTime.now().minusDays(30), within(5, ChronoUnit.SECONDS));
	}
}
