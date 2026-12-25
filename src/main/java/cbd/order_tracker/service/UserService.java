package cbd.order_tracker.service;

import cbd.order_tracker.model.dto.response.AttendanceEmployeeDto;
import cbd.order_tracker.model.dto.response.UserDto;

import java.util.List;

public interface UserService {

	List<UserDto> allUsers();

	List<AttendanceEmployeeDto> attendanceEmployees();

	UserDto currentUser();
}
