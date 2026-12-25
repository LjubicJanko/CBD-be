package cbd.order_tracker.util;

import cbd.order_tracker.model.User;
import cbd.order_tracker.model.dto.response.AttendanceEmployeeDto;
import cbd.order_tracker.model.dto.response.PrivilegeDto;
import cbd.order_tracker.model.dto.response.RoleDto;
import cbd.order_tracker.model.dto.response.UserDto;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Set;
import java.util.stream.Collectors;

public class UserMapper {
	public static AttendanceEmployeeDto toAttendanceEmployeeDto(User user) {
		return new AttendanceEmployeeDto(user.getId(), user.getFullName(), user.getUsername());
	}

	public static UserDto toUserDto(User user) {
		UserDto userDto = new UserDto();
		userDto.setId(user.getId());
		userDto.setUsername(user.getUsername());
		userDto.setFullName(user.getFullName());
		if (user.getCreatedAt() != null) {
			userDto.setCreatedAt(user.getCreatedAt().toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime());
		}
		userDto.setRoles(user.getRoles() == null ? Set.of() : user.getRoles().stream()
				.map(role -> new RoleDto(role.getId(), role.getName(), role.getPrivileges() == null ? Set.of()
						: role.getPrivileges().stream().map(p -> new PrivilegeDto(p.getId(), p.getName())).collect(Collectors.toSet())))
				.collect(Collectors.toSet()));
		userDto.setSuperadmin(user.isSuperadmin());
		return userDto;
	}
}