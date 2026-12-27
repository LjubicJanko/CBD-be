package cbd.order_tracker.exceptions;

public class TooManyCustomerOrdersException extends RuntimeException {
	public TooManyCustomerOrdersException(String message) {
		super(message);
	}
}
