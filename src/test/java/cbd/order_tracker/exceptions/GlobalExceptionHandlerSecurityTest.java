package cbd.order_tracker.exceptions;

import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.security.SignatureException;
import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.LockedException;

import static org.assertj.core.api.Assertions.assertThat;

/** The security cases that used to share the catch-all handler keep their status codes. */
class GlobalExceptionHandlerSecurityTest {

	private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

	@Test
	void badCredentialsIs401() {
		ProblemDetail pd = handler.handleBadCredentials(new BadCredentialsException("Bad credentials"));
		assertThat(pd.getStatus()).isEqualTo(401);
		assertThat(pd.getProperties()).containsEntry("description", "The username or password is incorrect");
	}

	@Test
	void missingAuthenticationIs401() {
		ProblemDetail pd = handler.handleMissingAuthentication(new AuthenticationCredentialsNotFoundException("No authenticated user"));
		assertThat(pd.getStatus()).isEqualTo(401);
	}

	@Test
	void lockedAccountIs403() {
		ProblemDetail pd = handler.handleAccountStatus(new LockedException("locked"));
		assertThat(pd.getStatus()).isEqualTo(403);
		assertThat(pd.getProperties()).containsEntry("description", "The account is locked");
	}

	@Test
	void accessDeniedIs403() {
		ProblemDetail pd = handler.handleAccessDenied(new AccessDeniedException("nope"));
		assertThat(pd.getStatus()).isEqualTo(403);
	}

	@Test
	void invalidJwtSignatureIs403() {
		ProblemDetail pd = handler.handleInvalidJwtSignature(new SignatureException("bad sig"));
		assertThat(pd.getStatus()).isEqualTo(403);
	}

	@Test
	void expiredJwtIs498() {
		ProblemDetail pd = handler.handleExpiredJwt(new ExpiredJwtException(null, null, "expired"));
		assertThat(pd.getStatus()).isEqualTo(498);
	}

	@Test
	void anythingElseIs500() {
		ProblemDetail pd = handler.handleUnexpected(new NullPointerException("boom"));
		assertThat(pd.getStatus()).isEqualTo(500);
		assertThat(pd.getProperties()).containsEntry("description", "Unknown internal server error.");
	}
}
