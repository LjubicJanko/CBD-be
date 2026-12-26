package cbd.order_tracker.exceptions;

import cbd.order_tracker.model.OrderStatus;

public class OrderAlreadyMovedException extends RuntimeException {
	public OrderAlreadyMovedException(OrderStatus currentStatus) {
		super("The order was already moved and is now at " + currentStatus);
	}
}
