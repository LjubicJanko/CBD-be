package cbd.order_tracker.controller;

import cbd.order_tracker.config.TenantContext;
import cbd.order_tracker.model.dto.request.ChangePasswordDto;
import cbd.order_tracker.model.dto.request.RegisterUserDto;
import cbd.order_tracker.model.dto.response.UserDto;
import cbd.order_tracker.model.dto.request.UpdateOwnTenantReqDto;
import cbd.order_tracker.model.dto.response.TenantResDto;
import cbd.order_tracker.service.AuthenticationService;
import cbd.order_tracker.service.PlatformService;
import cbd.order_tracker.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RequestMapping("/api/profile")
@RestController
public class ProfileController {

	private final UserService userService;

	private final AuthenticationService authenticationService;

	private final PlatformService platformService;

	public ProfileController(UserService userService, AuthenticationService authenticationService, PlatformService platformService) {
		this.userService = userService;
		this.authenticationService = authenticationService;
		this.platformService = platformService;
	}

	@GetMapping("/tenant")
	@PreAuthorize("hasRole('company_admin')")
	public ResponseEntity<TenantResDto> getOwnTenant() {
		return ResponseEntity.ok(platformService.getTenantById(ownTenantId()));
	}

	@PutMapping("/tenant")
	@PreAuthorize("hasRole('company_admin')")
	public ResponseEntity<TenantResDto> updateOwnTenant(@Valid @RequestBody UpdateOwnTenantReqDto dto) {
		return ResponseEntity.ok(platformService.updateOwnTenant(ownTenantId(), dto));
	}

	@PostMapping(value = "/tenant/logo", consumes = "multipart/form-data")
	@PreAuthorize("hasRole('company_admin')")
	public ResponseEntity<TenantResDto> uploadOwnLogo(@RequestParam("logo") MultipartFile logo) {
		return ResponseEntity.ok(platformService.uploadLogo(ownTenantId(), logo));
	}

	@DeleteMapping("/tenant/logo")
	@PreAuthorize("hasRole('company_admin')")
	public ResponseEntity<Void> deleteOwnLogo() {
		platformService.deleteLogo(ownTenantId());
		return ResponseEntity.ok().build();
	}

	private Long ownTenantId() {
		if (TenantContext.isSuperadmin()) {
			throw new AccessDeniedException("Superadmin has no own tenant; use /api/platform");
		}
		Long tenantId = TenantContext.getTenantId();
		if (tenantId == null) {
			throw new AccessDeniedException("No tenant context");
		}
		return tenantId;
	}


	@GetMapping("/admin/allUsers")
	@PreAuthorize("hasRole('SUPERADMIN') or hasRole('company_admin')")
	public ResponseEntity<List<UserDto>> allUsers() {
		return ResponseEntity.ok(userService.allUsers());
	}

	@PostMapping("/signup")
	@PreAuthorize("hasRole('SUPERADMIN') or hasRole('company_admin')")
	public ResponseEntity<UserDto> register(@Valid @RequestBody RegisterUserDto registerUserDto) {
		return ResponseEntity.ok(authenticationService.signup(registerUserDto));
	}


	@PutMapping("/change-password")
	public ResponseEntity<UserDto> changePassword(@Valid @RequestBody ChangePasswordDto changePasswordDto) {
		return ResponseEntity.ok(authenticationService.changePassword(changePasswordDto));
	}
}
