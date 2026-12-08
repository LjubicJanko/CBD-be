package cbd.order_tracker.model.dto.response;

import cbd.order_tracker.model.NotificationActorType;
import cbd.order_tracker.model.NotificationType;
import cbd.order_tracker.model.OrderExecutionStatus;
import cbd.order_tracker.model.OrderStatus;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * An in-app notification as the current user sees it; actorName is null for customer actions.
 * customerName and customerPhone are read live from the order and only filled for company admins
 * on EXTENSION_REQUESTED notifications; null otherwise.
 */
@Data
public class NotificationDto {
	private Long id;
	private NotificationType type;
	private Long orderId;
	private String orderName;
	private Long historyId;
	private NotificationActorType actorType;
	private String actorName;
	private OrderStatus fromStatus;
	private OrderStatus toStatus;
	private OrderExecutionStatus fromExecutionStatus;
	private OrderExecutionStatus executionStatus;
	private boolean read;
	private LocalDateTime createdAt;
	private String customerName;
	private String customerPhone;
}
