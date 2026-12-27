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

final class NotificationRecipientRules {

	static final String ADMIN_ROLE = "company_admin";

	private static final Map<OrderStatus, String> MOVE_OUT_PRIVILEGE = new EnumMap<>(Map.of(
			OrderStatus.PENDING, "move-to-print-ready",
			OrderStatus.DESIGN, "move-to-print-ready",
			OrderStatus.PRINT_READY, "move-to-printing",
			OrderStatus.PRINTING, "move-to-sewing",
			OrderStatus.SEWING, "move-to-ship-ready",
			OrderStatus.SHIP_READY, "move-to-shipped",
			OrderStatus.SHIPPED, "move-to-done"));

	private static final Set<OrderStatus> DEADLINE_STAGES = EnumSet.range(OrderStatus.PENDING, OrderStatus.SHIP_READY);

	private NotificationRecipientRules() {
	}

	record Change(NotificationType type, Integer actorId, boolean actorIsAdmin,
			OrderStatus fromStatus, OrderStatus toStatus, OrderStatus currentStatus) {
	}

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
			case ORDER_AT_RISK, ORDER_LATE -> canActOn(privileges, change.currentStatus());
			case CUSTOMER_ORDER_REQUESTED -> false;
		};
	}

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
		if (DEADLINE_STAGES.stream().anyMatch(stage -> canActOn(privileges, stage))) {
			types.add(NotificationType.ORDER_AT_RISK);
			types.add(NotificationType.ORDER_LATE);
		}
		return types;
	}

	static String moveOutPrivilege(OrderStatus stage) {
		return stage == null ? null : MOVE_OUT_PRIVILEGE.get(stage);
	}

	private static boolean canActOn(Set<String> privileges, OrderStatus stage) {
		String privilege = moveOutPrivilege(stage);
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
