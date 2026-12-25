package cbd.order_tracker.service.impl;

import cbd.order_tracker.config.TenantContext;
import cbd.order_tracker.model.User;
import cbd.order_tracker.model.dto.response.AttendanceEmployeeDto;
import cbd.order_tracker.model.dto.response.UserDto;
import cbd.order_tracker.repository.UserRepository;
import cbd.order_tracker.service.UserService;
import cbd.order_tracker.util.UserMapper;
import cbd.order_tracker.util.UserUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

	private final UserRepository userRepository;

	@Override
	@Transactional(readOnly = true)
	public List<UserDto> allUsers() {
		return userRepository.findAllWithRolesAndPrivileges(TenantContext.requireTenantId())
				.stream()
				.map(UserMapper::toUserDto)
				.toList();
	}

	@Override
	@Transactional(readOnly = true)
	public List<AttendanceEmployeeDto> attendanceEmployees() {
		return userRepository.findAllWithRolesAndPrivileges(TenantContext.requireTenantId())
				.stream()
				.map(UserMapper::toAttendanceEmployeeDto)
				.toList();
	}

	@Override
	public UserDto currentUser() {
		User user = UserUtil.getCurrentUser();
		if (user == null) {
			throw new AuthenticationCredentialsNotFoundException("No authenticated user");
		}
		return UserMapper.toUserDto(user);
	}
}
