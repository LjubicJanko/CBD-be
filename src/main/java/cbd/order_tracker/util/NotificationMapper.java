package cbd.order_tracker.util;

import cbd.order_tracker.model.Notification;
import cbd.order_tracker.model.dto.response.NotificationDto;

public class NotificationMapper {

	private NotificationMapper() {
	}

	public static NotificationDto toDto(Notification notification) {
		NotificationDto dto = new NotificationDto();
		dto.setId(notification.getId());
		dto.setType(notification.getType());
		dto.setOrderId(notification.getOrderId());
		dto.setOrderName(notification.getOrderName());
		dto.setHistoryId(notification.getHistoryId());
		dto.setActorType(notification.getActorType());
		dto.setActorName(notification.getActorName());
		dto.setFromStatus(notification.getFromStatus());
		dto.setToStatus(notification.getToStatus());
		dto.setFromExecutionStatus(notification.getFromExecutionStatus());
		dto.setExecutionStatus(notification.getExecutionStatus());
		dto.setDueDate(notification.getDueDate());
		dto.setRead(notification.getReadAt() != null);
		dto.setCreatedAt(notification.getCreatedAt());
		return dto;
	}
}
