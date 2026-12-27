package cbd.order_tracker.exceptions;

import cbd.order_tracker.exceptions.ResourceNotFound;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.security.SignatureException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AccountStatusException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.server.ResponseStatusException;

import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	@ExceptionHandler({
			OrderNotFoundException.class,
			TenantNotFoundException.class,
			RoleNotFoundException.class,
			UserNotFoundException.class,
			BannerNotFoundException.class,
			PaymentNotFoundException.class,
			NotificationNotFoundException.class,
			ResourceNotFound.class
	})
	public ProblemDetail handleNotFound(RuntimeException exception) {
		ProblemDetail errorDetail = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(404), exception.getMessage());
		errorDetail.setProperty("description", exception.getMessage());
		return errorDetail;
	}

	@ExceptionHandler({OrderAlreadyMovedException.class, OrderNotEditableException.class})
	public ProblemDetail handleOrderConflict(RuntimeException exception) {
		ProblemDetail errorDetail = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(409), exception.getMessage());
		errorDetail.setProperty("description", exception.getMessage());
		return errorDetail;
	}

	@ExceptionHandler(TooManyCustomerOrdersException.class)
	public ProblemDetail handleTooManyCustomerOrders(TooManyCustomerOrdersException exception) {
		ProblemDetail errorDetail = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(429), exception.getMessage());
		errorDetail.setProperty("description", exception.getMessage());
		return errorDetail;
	}

	@ExceptionHandler(MaxUploadSizeExceededException.class)
	public ProblemDetail handleUploadTooLarge(MaxUploadSizeExceededException exception) {
		String message = "The upload is too large";
		ProblemDetail errorDetail = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(413), message);
		errorDetail.setProperty("description", message);
		return errorDetail;
	}

	@ExceptionHandler(MultipartException.class)
	public ProblemDetail handleMalformedMultipart(MultipartException exception) {
		String message = "The multipart request is malformed";
		ProblemDetail errorDetail = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(400), message);
		errorDetail.setProperty("description", message);
		return errorDetail;
	}

	@ExceptionHandler(MissingServletRequestPartException.class)
	public ProblemDetail handleMissingPart(MissingServletRequestPartException exception) {
		String message = "The part '" + exception.getRequestPartName() + "' is required";
		ProblemDetail errorDetail = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(400), message);
		errorDetail.setProperty("description", message);
		return errorDetail;
	}

	@ExceptionHandler(HttpMediaTypeNotSupportedException.class)
	public ProblemDetail handleUnsupportedMediaType(HttpMediaTypeNotSupportedException exception) {
		ProblemDetail errorDetail = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(415), exception.getMessage());
		errorDetail.setProperty("description", "Unsupported content type");
		return errorDetail;
	}

	@ExceptionHandler(TenantInactiveException.class)
	public ProblemDetail handleTenantInactive(TenantInactiveException exception) {
		ProblemDetail errorDetail = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(410), exception.getMessage());
		errorDetail.setProperty("description", "The tenant is deactivated");
		return errorDetail;
	}

	@ExceptionHandler(IllegalStateException.class)
	public ProblemDetail handleIllegalStateException(IllegalStateException exception) {
		ProblemDetail errorDetail = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(400), exception.getMessage());
		errorDetail.setProperty("description", exception.getMessage());
		return errorDetail;
	}

	@ExceptionHandler(IllegalArgumentException.class)
	public ProblemDetail handleIllegalArgumentException(IllegalArgumentException exception) {
		ProblemDetail errorDetail = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(400), exception.getMessage());
		errorDetail.setProperty("description", exception.getMessage());
		return errorDetail;
	}

	@ExceptionHandler(AttendanceDomainException.class)
	public ProblemDetail handleAttendanceDomain(AttendanceDomainException ex) {
		ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(422), ex.getMessage());
		pd.setProperty("reason", ex.getReason().code());
		return pd;
	}

	@ExceptionHandler(ResponseStatusException.class)
	public ProblemDetail handleResponseStatusException(ResponseStatusException exception) {
		ProblemDetail errorDetail = ProblemDetail.forStatusAndDetail(exception.getStatusCode(), exception.getReason());
		errorDetail.setProperty("description", exception.getReason());
		return errorDetail;
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ProblemDetail handleValidation(MethodArgumentNotValidException exception) {
		String message = exception.getBindingResult().getFieldErrors().stream()
				.map(fe -> fe.getField() + ": " + fe.getDefaultMessage())
				.collect(Collectors.joining("; "));
		ProblemDetail errorDetail = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(400), message);
		errorDetail.setProperty("description", message);
		return errorDetail;
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ProblemDetail handleUnreadableBody(HttpMessageNotReadableException exception) {
		String message = "The request body is missing or malformed";
		ProblemDetail errorDetail = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(400), message);
		errorDetail.setProperty("description", message);
		return errorDetail;
	}

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	public ProblemDetail handleTypeMismatch(MethodArgumentTypeMismatchException exception) {
		String message = "Invalid value for parameter '" + exception.getName() + "'";
		ProblemDetail errorDetail = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(400), message);
		errorDetail.setProperty("description", message);
		return errorDetail;
	}

	@ExceptionHandler(BadCredentialsException.class)
	public ProblemDetail handleBadCredentials(BadCredentialsException exception) {
		ProblemDetail errorDetail = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(401), exception.getMessage());
		errorDetail.setProperty("description", "The username or password is incorrect");
		return errorDetail;
	}

	@ExceptionHandler(AuthenticationCredentialsNotFoundException.class)
	public ProblemDetail handleMissingAuthentication(AuthenticationCredentialsNotFoundException exception) {
		ProblemDetail errorDetail = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(401), exception.getMessage());
		errorDetail.setProperty("description", "Authentication is required");
		return errorDetail;
	}

	@ExceptionHandler(AccountStatusException.class)
	public ProblemDetail handleAccountStatus(AccountStatusException exception) {
		ProblemDetail errorDetail = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(403), exception.getMessage());
		errorDetail.setProperty("description", "The account is locked");
		return errorDetail;
	}

	@ExceptionHandler(AccessDeniedException.class)
	public ProblemDetail handleAccessDenied(AccessDeniedException exception) {
		ProblemDetail errorDetail = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(403), exception.getMessage());
		errorDetail.setProperty("description", "You are not authorized to access this resource");
		return errorDetail;
	}

	@ExceptionHandler(SignatureException.class)
	public ProblemDetail handleInvalidJwtSignature(SignatureException exception) {
		ProblemDetail errorDetail = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(403), exception.getMessage());
		errorDetail.setProperty("description", "The JWT signature is invalid");
		return errorDetail;
	}

	@ExceptionHandler(ExpiredJwtException.class)
	public ProblemDetail handleExpiredJwt(ExpiredJwtException exception) {
		ProblemDetail errorDetail = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(498), exception.getMessage());
		errorDetail.setProperty("description", "The JWT token has expired");
		return errorDetail;
	}

	@ExceptionHandler(Exception.class)
	public ProblemDetail handleUnexpected(Exception exception) {
		log.error("Unhandled exception", exception);
		ProblemDetail errorDetail = ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(500), exception.getMessage());
		errorDetail.setProperty("description", "Unknown internal server error.");
		return errorDetail;
	}
}
