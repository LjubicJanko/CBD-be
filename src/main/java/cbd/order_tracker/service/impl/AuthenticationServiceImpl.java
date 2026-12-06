package cbd.order_tracker.service.impl;

import cbd.order_tracker.config.TenantContext;
import cbd.order_tracker.exceptions.RoleNotFoundException;
import cbd.order_tracker.exceptions.TenantNotFoundException;
import cbd.order_tracker.exceptions.UserNotFoundException;
import cbd.order_tracker.model.Privilege;
import cbd.order_tracker.model.Tenant;
import cbd.order_tracker.model.User;
import cbd.order_tracker.model.dto.request.ChangePasswordDto;
import cbd.order_tracker.model.dto.request.LoginUserDto;
import cbd.order_tracker.model.dto.request.RegisterUserDto;
import cbd.order_tracker.model.dto.response.UserDto;
import cbd.order_tracker.model.dto.response.LoginResponse;
import cbd.order_tracker.model.enums.Feature;
import cbd.order_tracker.repository.PrivilegeRepository;
import cbd.order_tracker.repository.RolesRepository;
import cbd.order_tracker.repository.TenantRepository;
import cbd.order_tracker.repository.UserRepository;
import cbd.order_tracker.service.AuthenticationService;
import cbd.order_tracker.service.JwtService;
import cbd.order_tracker.util.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AuthenticationServiceImpl implements AuthenticationService {

	private final UserRepository userRepository;
	private final AuthenticationManager authenticationManager;
	private final PasswordEncoder passwordEncoder;
	private final RolesRepository rolesRepository;
	private final TenantRepository tenantRepository;
	private final PrivilegeRepository privilegeRepository;
	private final JwtService jwtService;

	@Override
	public LoginResponse login(LoginUserDto loginUserDto) {
		User authenticatedUser = authenticate(loginUserDto);

		Map<String, Object> extraClaims = new HashMap<>();
		Tenant tenant = authenticatedUser.getTenant();
		extraClaims.put("tenantId", tenant != null ? tenant.getId() : null);
		extraClaims.put("superadmin", authenticatedUser.isSuperadmin());

		String jwtToken = jwtService.generateToken(extraClaims, authenticatedUser);
		LoginResponse loginResponse = new LoginResponse(
				authenticatedUser.getId(),
				jwtToken,
				jwtService.getExpirationTime(),
				authenticatedUser.getRoles(),
				authenticatedUser.getFullName(),
				authenticatedUser.getUsername(),
				tenant != null ? tenant.getId() : null,
				tenant != null ? tenant.getSlug() : null,
				authenticatedUser.isSuperadmin()
		);

		if (tenant != null && tenant.getLogoBytes() != null && tenant.getLogoBytes().length > 0) {
			loginResponse.setTenantLogoUrl("/api/public/tenants/" + tenant.getSlug() + "/logo");
		}

		loginResponse.setFeatures(tenant != null ? new HashSet<>(tenant.getFeatures()) : new HashSet<>());

		// Lets the themed UI apply immediately on login. Superadmin has no tenant -> both null.
		loginResponse.setTenantAccentColor(tenant != null ? tenant.getAccentColor() : null);
		loginResponse.setTenantBackgroundColor(tenant != null ? tenant.getBackgroundColor() : null);
		loginResponse.setTenantTextColor(tenant != null ? tenant.getTextColor() : null);
		loginResponse.setTenantMutedTextColor(tenant != null ? tenant.getMutedTextColor() : null);
		loginResponse.setTenantSubtleTextColor(tenant != null ? tenant.getSubtleTextColor() : null);

		// Response-shaping only: superadmin has no users_roles row in DB.
		// We project as company_admin + all privileges so the FE's privilege gates
		// light up uniformly. The actual granted authority is ROLE_SUPERADMIN.
		if (authenticatedUser.isSuperadmin()) {
			loginResponse.setRoles(Set.of("company_admin"));
			loginResponse.setPrivileges(getAllPrivilegeNames());
			// Superadmin bypasses feature gates; expose all modules so the FE shows them.
			loginResponse.setFeatures(new HashSet<>(Feature.KEYS));
		}

		return loginResponse;
	}

	@Override
	@Transactional
	public UserDto signup(RegisterUserDto registerUserDto) {
		var role = rolesRepository.findByNameWithPrivileges(registerUserDto.getRole())
				.orElseThrow(() -> new RoleNotFoundException("Role not found"));

		Tenant tenant;
		if (TenantContext.isSuperadmin() && registerUserDto.getTenantId() != null) {
			tenant = tenantRepository.findById(registerUserDto.getTenantId())
					.orElseThrow(() -> new TenantNotFoundException("Tenant not found"));
		} else {
			Long tenantId = TenantContext.getTenantId();
			if (tenantId == null) {
				throw new IllegalStateException("No tenant context for user creation");
			}
			tenant = tenantRepository.findById(tenantId)
					.orElseThrow(() -> new TenantNotFoundException("Tenant not found"));
		}

		var user = new User(registerUserDto, role, passwordEncoder.encode(registerUserDto.getPassword()), tenant);
		return UserMapper.toUserDto(userRepository.save(user));
	}

	@Override
	@Transactional
	public UserDto changePassword(ChangePasswordDto changePasswordDto) {
		var user = userRepository.findByUsernameWithRolesAndPrivileges(changePasswordDto.getUsername())
				.orElseThrow(() -> new UserNotFoundException("User not found"));
		if (user.isSuperadmin()) {
			throw new AccessDeniedException("Superadmin password cannot be changed through the application");
		}
		if (!passwordEncoder.matches(changePasswordDto.getOldPassword(), user.getPassword())) {
			throw new IllegalArgumentException("Old password is incorrect");
		}
		user.setPassword(passwordEncoder.encode(changePasswordDto.getNewPassword()));
		var savedUser = userRepository.save(user);
		return UserMapper.toUserDto(savedUser);
	}

	private Set<String> getAllPrivilegeNames() {
		return privilegeRepository.findAll().stream()
				.map(Privilege::getName)
				.collect(Collectors.toSet());
	}

	private User authenticate(LoginUserDto input) {
		Authentication authentication = authenticationManager.authenticate(
				new UsernamePasswordAuthenticationToken(
						input.getUsername(),
						input.getPassword()
				)
		);

		Object principal = authentication.getPrincipal();

		User user;
		if (principal instanceof User u) {
			user = u;
		} else if (principal instanceof UserDetails userDetails) {
			user = userRepository.findByUsernameWithRolesAndPrivileges(userDetails.getUsername())
					.orElseThrow(() -> new UserNotFoundException("User not found"));
		} else {
			throw new RuntimeException("Invalid principal type: " + principal.getClass().getName());
		}

		Tenant tenant = user.getTenant();
		if (!user.isSuperadmin() && (tenant == null || !tenant.isActive())) {
			throw new BadCredentialsException("Tenant is inactive");
		}
		return user;
	}
}
