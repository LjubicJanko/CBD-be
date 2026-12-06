package cbd.order_tracker.service;

import org.springframework.security.core.userdetails.UserDetails;

import java.util.Map;

public interface JwtService {

	String extractUsername(String token);

	Long extractTenantId(String token);

	boolean extractSuperadmin(String token);

	String generateToken(UserDetails userDetails);

	String generateToken(Map<String, Object> extraClaims, UserDetails userDetails);

	long getExpirationTime();

	boolean isTokenValid(String token, UserDetails userDetails);
}
