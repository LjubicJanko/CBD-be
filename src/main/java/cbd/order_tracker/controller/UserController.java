package cbd.order_tracker.controller;

import cbd.order_tracker.model.dto.response.UserDto;
import cbd.order_tracker.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RequestMapping("/api/users")
@RestController
@RequiredArgsConstructor
public class UserController {

	private final UserService userService;

	@GetMapping("/me")
	public ResponseEntity<UserDto> authenticatedUser() {
		return ResponseEntity.ok(userService.currentUser());
	}
}
