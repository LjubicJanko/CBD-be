package cbd.order_tracker.service.impl;

import cbd.order_tracker.config.TenantContext;
import cbd.order_tracker.exceptions.NotificationNotFoundException;
import cbd.order_tracker.model.Notification;
import cbd.order_tracker.model.NotificationActorType;
import cbd.order_tracker.model.NotificationPreference;
import cbd.order_tracker.model.NotificationType;
import cbd.order_tracker.model.OrderExecutionStatus;
import cbd.order_tracker.model.OrderRecord;
import cbd.order_tracker.model.OrderStatus;
import cbd.order_tracker.model.User;
import cbd.order_tracker.model.dto.request.NotificationPreferenceReqDto;
import cbd.order_tracker.model.dto.response.NotificationDto;
import cbd.order_tracker.model.dto.response.NotificationPreferenceDto;
import cbd.order_tracker.model.dto.response.PageableResponse;
import cbd.order_tracker.model.dto.response.UnreadCountDto;
import cbd.order_tracker.repository.NotificationPreferenceRepository;
import cbd.order_tracker.repository.NotificationRepository;
import cbd.order_tracker.repository.OrderRepository;
import cbd.order_tracker.repository.OrderRepository.CustomerContactView;
import cbd.order_tracker.repository.UserRepository;
import cbd.order_tracker.service.NotificationService;
import cbd.order_tracker.service.impl.NotificationRecipientRules.Change;
import cbd.order_tracker.util.NotificationMapper;
import cbd.order_tracker.util.UserUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class NotificationServiceImpl implements NotificationService {

	static final int RETENTION_DAYS = 30;
	private static final int MAX_PER_PAGE = 100;

	private final NotificationRepository notificationRepository;
	private final NotificationPreferenceRepository preferenceRepository;
	private final UserRepository userRepository;
	private final OrderRepository orderRepository;

	// ------------------------------------------------------------------ fan-out

	@Transactional
	@Override
	public void notifyExtensionRequested(OrderRecord order, Long historyId) {
		Change change = new Change(NotificationType.EXTENSION_REQUESTED, null, false, null, null, order.getStatus());
		fanOut(order, change, historyId, NotificationActorType.CUSTOMER, null, n -> { });
	}

	@Transactional
	@Override
	public void notifyStatusChanged(OrderRecord order, OrderStatus fromStatus, OrderStatus toStatus, Long historyId) {
		User actor = UserUtil.getCurrentUser();
		Change change = new Change(NotificationType.STATUS_CHANGED, actorId(actor), actorIsAdmin(actor),
				fromStatus, toStatus, order.getStatus());
		fanOut(order, change, historyId, NotificationActorType.STAFF, UserUtil.getCurrentUserName(), n -> {
			n.setFromStatus(fromStatus);
			n.setToStatus(toStatus);
		});
	}

	@Transactional
	@Override
	public void notifyExecutionStatusChanged(OrderRecord order, OrderExecutionStatus fromExecutionStatus,
			OrderExecutionStatus executionStatus, Long historyId) {
		User actor = UserUtil.getCurrentUser();
		Change change = new Change(NotificationType.EXECUTION_STATUS_CHANGED, actorId(actor), actorIsAdmin(actor),
				null, null, order.getStatus());
		fanOut(order, change, historyId, NotificationActorType.STAFF, UserUtil.getCurrentUserName(), n -> {
			n.setFromExecutionStatus(fromExecutionStatus);
			n.setExecutionStatus(executionStatus);
		});
	}

	@Transactional
	@Override
	public void notifyExtensionsCombined(OrderRecord mainOrder, Long historyId) {
		User actor = UserUtil.getCurrentUser();
		Change change = new Change(NotificationType.EXTENSIONS_COMBINED, actorId(actor), actorIsAdmin(actor),
				null, null, mainOrder.getStatus());
		fanOut(mainOrder, change, historyId, NotificationActorType.STAFF, UserUtil.getCurrentUserName(), n -> { });
	}

	private static Integer actorId(User actor) {
		return actor != null ? actor.getId() : null;
	}

	/** Superadmin (also when impersonating a tenant) counts as an admin actor, like OrderMapper.isAdmin. */
	private static boolean actorIsAdmin(User actor) {
		return TenantContext.isSuperadmin()
				|| (actor != null && (actor.isSuperadmin() || NotificationRecipientRules.isAdmin(actor.getRoles())));
	}

	/**
	 * One query for the order's tenant users (roles + privileges), one for the users who switched the
	 * type off, then a single saveAll. Runs in the caller's transaction.
	 */
	private void fanOut(OrderRecord order, Change change, Long historyId, NotificationActorType actorType,
			String actorName, Consumer<Notification> details) {
		if (order.getTenant() == null || order.getTenant().getId() == null) {
			return;
		}
		Long tenantId = order.getTenant().getId();
		List<User> candidates = userRepository.findAllWithRolesAndPrivileges(tenantId).stream()
				.filter(user -> NotificationRecipientRules.receives(user, change))
				.toList();
		if (candidates.isEmpty()) {
			return;
		}
		Set<Integer> disabled = new HashSet<>(preferenceRepository.findDisabledUserIds(tenantId, change.type()));
		LocalDateTime now = LocalDateTime.now();
		List<Notification> notifications = candidates.stream()
				.filter(user -> !disabled.contains(user.getId()))
				.map(user -> {
					Notification n = new Notification();
					n.setTenantId(tenantId);
					n.setUserId(user.getId());
					n.setType(change.type());
					n.setOrderId(order.getId());
					n.setOrderName(order.getName());
					n.setHistoryId(historyId);
					n.setActorType(actorType);
					n.setActorName(actorName);
					n.setCreatedAt(now);
					details.accept(n);
					return n;
				})
				.toList();
		if (!notifications.isEmpty()) {
			notificationRepository.saveAll(notifications);
		}
	}

	// ------------------------------------------------------------------ current user's notifications

	/** The current user's id and tenant, or null when they cannot have notifications (superadmin, no tenant). */
	private record Owner(Long tenantId, Integer userId, User user) {
	}

	private static Owner owner() {
		User user = UserUtil.getCurrentUser();
		if (user == null) {
			throw new AuthenticationCredentialsNotFoundException("No authenticated user");
		}
		Long tenantId = TenantContext.getTenantId();
		if (tenantId == null || user.isSuperadmin() || TenantContext.isSuperadmin()) {
			return null;
		}
		return new Owner(tenantId, user.getId(), user);
	}

	@Transactional(readOnly = true)
	@Override
	public PageableResponse<NotificationDto> list(Integer page, Integer perPage, boolean unreadOnly) {
		if (page == null || page < 0) {
			throw new IllegalArgumentException("page must be 0 or greater");
		}
		if (perPage == null || perPage < 1 || perPage > MAX_PER_PAGE) {
			throw new IllegalArgumentException("perPage must be between 1 and " + MAX_PER_PAGE);
		}
		Owner owner = owner();
		if (owner == null) {
			return new PageableResponse<>(page, perPage, 0, 0L, List.of());
		}
		PageRequest pageRequest = PageRequest.of(page, perPage,
				Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id")));
		Page<Notification> result = notificationRepository.findForUser(owner.tenantId(), owner.userId(), unreadOnly, pageRequest);
		Map<Long, CustomerContactView> contacts = customerContacts(owner, result.getContent());
		return new PageableResponse<>(page, perPage, result.getTotalPages(), result.getTotalElements(),
				result.getContent().stream().map(n -> withListTimeData(NotificationMapper.toDto(n), n, contacts)).toList());
	}

	/**
	 * Contact info of the page's EXTENSION_REQUESTED orders, in one tenant-scoped query, read live so
	 * later contact corrections show. Only company admins see it; everyone else gets an empty map.
	 */
	private Map<Long, CustomerContactView> customerContacts(Owner owner, List<Notification> notifications) {
		if (!NotificationRecipientRules.isAdmin(owner.user().getRoles())) {
			return Map.of();
		}
		Set<Long> orderIds = notifications.stream()
				.filter(n -> n.getType() == NotificationType.EXTENSION_REQUESTED)
				.map(Notification::getOrderId)
				.collect(Collectors.toSet());
		if (orderIds.isEmpty()) {
			return Map.of();
		}
		return orderRepository.findCustomerContacts(owner.tenantId(), orderIds).stream()
				.collect(Collectors.toMap(CustomerContactView::getId, c -> c, (a, b) -> a));
	}

	/** The one place where a notification type adds data that is not stored on the notification. */
	private static NotificationDto withListTimeData(NotificationDto dto, Notification notification,
			Map<Long, CustomerContactView> contacts) {
		if (notification.getType() == NotificationType.EXTENSION_REQUESTED) {
			CustomerContactView contact = contacts.get(notification.getOrderId());
			if (contact != null) {
				dto.setCustomerName(blankToNull(contact.getFullName()));
				dto.setCustomerPhone(blankToNull(contact.getPhoneNumber()));
			}
		}
		return dto;
	}

	private static String blankToNull(String value) {
		if (value == null) {
			return null;
		}
		String trimmed = value.trim();
		return trimmed.isEmpty() ? null : trimmed;
	}

	@Transactional(readOnly = true)
	@Override
	public UnreadCountDto unreadCount() {
		Owner owner = owner();
		if (owner == null) {
			return new UnreadCountDto(0);
		}
		return new UnreadCountDto(notificationRepository.countUnread(owner.tenantId(), owner.userId()));
	}

	@Transactional
	@Override
	public void setRead(Long id, boolean read) {
		Notification notification = findOwned(id);
		if (read && notification.getReadAt() == null) {
			notification.setReadAt(LocalDateTime.now());
		} else if (!read) {
			notification.setReadAt(null);
		}
		notificationRepository.save(notification);
	}

	@Transactional
	@Override
	public void markAllRead() {
		Owner owner = owner();
		if (owner != null) {
			notificationRepository.updateAllUnreadAsRead(owner.tenantId(), owner.userId(), LocalDateTime.now());
		}
	}

	@Transactional
	@Override
	public void delete(Long id) {
		notificationRepository.delete(findOwned(id));
	}

	@Transactional
	@Override
	public void deleteAll(boolean readOnly) {
		if (!readOnly) {
			throw new IllegalArgumentException("Only readOnly=true is supported");
		}
		Owner owner = owner();
		if (owner != null) {
			notificationRepository.deleteAllRead(owner.tenantId(), owner.userId());
		}
	}

	private Notification findOwned(Long id) {
		Owner owner = owner();
		if (owner == null) {
			throw new NotificationNotFoundException("Notification not found");
		}
		return notificationRepository.findOwned(id, owner.tenantId(), owner.userId())
				.orElseThrow(() -> new NotificationNotFoundException("Notification not found"));
	}

	// ------------------------------------------------------------------ preferences

	@Transactional(readOnly = true)
	@Override
	public List<NotificationPreferenceDto> getPreferences() {
		Owner owner = owner();
		if (owner == null) {
			return List.of();
		}
		return preferencesOf(owner);
	}

	@Transactional
	@Override
	public List<NotificationPreferenceDto> updatePreferences(List<NotificationPreferenceReqDto> preferences) {
		Owner owner = owner();
		Set<NotificationType> receivable = owner == null
				? Set.of()
				: NotificationRecipientRules.receivableTypes(owner.user().getRoles());
		for (NotificationPreferenceReqDto preference : preferences) {
			if (preference == null || preference.getType() == null || preference.getEnabled() == null) {
				throw new IllegalArgumentException("Each preference needs a type and enabled");
			}
			if (!receivable.contains(preference.getType())) {
				throw new IllegalArgumentException("Notification type " + preference.getType() + " cannot be received by this user");
			}
		}
		if (owner == null) {
			return List.of();
		}
		preferenceRepository.saveAll(preferences.stream()
				.map(p -> new NotificationPreference(owner.userId(), p.getType(), p.getEnabled()))
				.toList());
		return preferencesOf(owner);
	}

	private List<NotificationPreferenceDto> preferencesOf(Owner owner) {
		Map<NotificationType, Boolean> stored = preferenceRepository.findByUserId(owner.userId()).stream()
				.collect(Collectors.toMap(NotificationPreference::getType, NotificationPreference::isEnabled, (a, b) -> b));
		return NotificationRecipientRules.receivableTypes(owner.user().getRoles()).stream()
				.map(type -> new NotificationPreferenceDto(type, stored.getOrDefault(type, true)))
				.toList();
	}

	// ------------------------------------------------------------------ retention

	@Transactional
	@Override
	public int purgeExpired() {
		return notificationRepository.deleteCreatedBefore(LocalDateTime.now().minusDays(RETENTION_DAYS));
	}
}
