package cbd.order_tracker.service;

import cbd.order_tracker.model.dto.request.ChangePasswordDto;
import cbd.order_tracker.model.dto.request.LoginUserDto;
import cbd.order_tracker.model.dto.request.RegisterUserDto;
import cbd.order_tracker.model.dto.response.UserDto;
import cbd.order_tracker.model.dto.response.LoginResponse;

public interface AuthenticationService {

	LoginResponse login(LoginUserDto loginUserDto);

	UserDto signup(RegisterUserDto registerUserDto);

	UserDto changePassword(ChangePasswordDto changePasswordDto);
}
