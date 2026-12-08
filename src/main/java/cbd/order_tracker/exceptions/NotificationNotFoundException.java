package cbd.order_tracker.exceptions;

/** The notification does not exist or is not the current user's (the two are indistinguishable). */
public class NotificationNotFoundException extends RuntimeException {
	public NotificationNotFoundException(String message) {
		super(message);
	}
}
