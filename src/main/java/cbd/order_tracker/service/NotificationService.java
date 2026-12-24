package cbd.order_tracker.service;

import cbd.order_tracker.model.NotificationType;
import cbd.order_tracker.model.OrderExecutionStatus;
import cbd.order_tracker.model.OrderRecord;
import cbd.order_tracker.model.OrderStatus;
import cbd.order_tracker.model.dto.request.NotificationPreferenceReqDto;
import cbd.order_tracker.model.dto.response.NotificationDto;
import cbd.order_tracker.model.dto.response.NotificationPreferenceDto;
import cbd.order_tracker.model.dto.response.PageableResponse;
import cbd.order_tracker.model.dto.response.UnreadCountDto;

import java.time.LocalDate;
import java.util.List;

public interface NotificationService {

	void notifyExtensionRequested(OrderRecord order, Long pendingHistoryId);

	void notifyStatusChanged(OrderRecord order, OrderStatus fromStatus, OrderStatus toStatus, Long newStatusHistoryId);

	void notifyExecutionStatusChanged(OrderRecord order, OrderExecutionStatus fromExecutionStatus,
			OrderExecutionStatus executionStatus, Long executionStatusHistoryId);

	void notifyExtensionsCombined(OrderRecord mainOrder, Long combinedHistoryId);

	boolean alertDeadline(Long orderId, LocalDate dueDate, NotificationType type);

	PageableResponse<NotificationDto> list(Integer page, Integer perPage, boolean unreadOnly);

	UnreadCountDto unreadCount();

	void setRead(Long id, boolean read);

	void markAllRead();

	void delete(Long id);

	/** Deletes the current user's read notifications; only readOnly=true is supported. */
	void deleteAll(boolean readOnly);

	List<NotificationPreferenceDto> getPreferences();

	List<NotificationPreferenceDto> updatePreferences(List<NotificationPreferenceReqDto> preferences);

	int purgeExpired();
}
