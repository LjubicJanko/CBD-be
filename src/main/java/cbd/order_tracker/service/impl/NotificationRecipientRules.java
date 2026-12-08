package cbd.order_tracker.service.impl;

import cbd.order_tracker.model.NotificationType;
import cbd.order_tracker.model.OrderStatus;
import cbd.order_tracker.model.Privilege;
import cbd.order_tracker.model.Role;
import cbd.order_tracker.model.User;

import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Who receives which order change notification, and which types a user can ever receive.
 * Pure rules over a stored user's roles and privileges; no data access.
 */
final class NotificationRecipientRules {

	static final String ADMIN_ROLE = "company_admin";

	/** The privilege that moves an order out of each stage (DONE has none). */
	private static final Map<OrderStatus, String> MOVE_OUT_PRIVILEGE = new EnumMap<>(Map.of(
			OrderStatus.PENDING, "move-to-print-ready",
			OrderStatus.DESIGN, "move-to-print-ready",
			OrderStatus.PRINT_READY, "move-to-printing",
			OrderStatus.PRINTING, "move-to-sewing",
			OrderStatus.SEWING, "move-to-ship-ready",
			OrderStatus.SHIP_READY, "move-to-shipped",
			OrderStatus.SHIPPED, "move-to-done"));

	private NotificationRecipientRules() {
	}

	/** The details of one change that the rules look at. */
	record Change(NotificationType type, Integer actorId, boolean actorIsAdmin,
			OrderStatus fromStatus, OrderStatus toStatus, OrderStatus currentStatus) {
	}

	/** Role {@code company_admin}, for a stored user (superadmin impersonation is not a role). */
	static boolean isAdmin(Collection<Role> roles) {
		return roles != null && roles.stream().anyMatch(role -> ADMIN_ROLE.equals(role.getName()));
	}

	static boolean receives(User user, Change change) {
		if (user.isSuperadmin() || user.getId() == null) {
			return false;
		}
		if (change.actorId() != null && Objects.equals(user.getId(), change.actorId())) {
			return false;
		}
		if (isAdmin(user.getRoles())) {
			return true;
		}
		Set<String> privileges = privileges(user.getRoles());
		return switch (change.type()) {
			case EXTENSION_REQUESTED -> canActOn(privileges, OrderStatus.PENDING);
			case STATUS_CHANGED -> change.actorIsAdmin()
					&& (canActOn(privileges, change.fromStatus()) || canActOn(privileges, change.toStatus()));
			case EXECUTION_STATUS_CHANGED -> change.actorIsAdmin() && canActOn(privileges, change.currentStatus());
			case EXTENSIONS_COMBINED -> change.actorIsAdmin() && canActOn(privileges, OrderStatus.PENDING);
		};
	}

	/** The types a user with these roles can ever receive, in enum order. */
	static Set<NotificationType> receivableTypes(Collection<Role> roles) {
		if (isAdmin(roles)) {
			return EnumSet.allOf(NotificationType.class);
		}
		Set<String> privileges = privileges(roles);
		Set<NotificationType> types = EnumSet.noneOf(NotificationType.class);
		if (privileges.stream().anyMatch(MOVE_OUT_PRIVILEGE::containsValue)) {
			types.add(NotificationType.STATUS_CHANGED);
			types.add(NotificationType.EXECUTION_STATUS_CHANGED);
		}
		if (canActOn(privileges, OrderStatus.PENDING)) {
			types.add(NotificationType.EXTENSION_REQUESTED);
			types.add(NotificationType.EXTENSIONS_COMBINED);
		}
		return types;
	}

	private static boolean canActOn(Set<String> privileges, OrderStatus stage) {
		String privilege = stage == null ? null : MOVE_OUT_PRIVILEGE.get(stage);
		return privilege != null && privileges.contains(privilege);
	}

	private static Set<String> privileges(Collection<Role> roles) {
		if (roles == null) {
			return Set.of();
		}
		return roles.stream()
				.filter(role -> role.getPrivileges() != null)
				.flatMap(role -> role.getPrivileges().stream())
				.map(Privilege::getName)
				.collect(Collectors.toSet());
	}
}
