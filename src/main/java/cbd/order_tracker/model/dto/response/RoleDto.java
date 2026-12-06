package cbd.order_tracker.model.dto.response;

import java.util.Set;

/** A role as listed on a user: same JSON as the Role entity had ({@code id, name, privileges}). */
public record RoleDto(Long id, String name, Set<PrivilegeDto> privileges) {
}
