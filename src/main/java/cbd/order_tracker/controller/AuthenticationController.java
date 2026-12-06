package cbd.order_tracker.controller;

import jakarta.validation.Valid;
import cbd.order_tracker.model.dto.request.LoginUserDto;
import cbd.order_tracker.model.dto.response.LoginResponse;
import cbd.order_tracker.service.AuthenticationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RequestMapping("/api/auth")
@RestController
@RequiredArgsConstructor
public class AuthenticationController {

	private final AuthenticationService authenticationService;

	@PostMapping("/login")
	public ResponseEntity<LoginResponse> authenticate(@Valid @RequestBody LoginUserDto loginUserDto) {
		return ResponseEntity.ok(authenticationService.login(loginUserDto));
	}
}
