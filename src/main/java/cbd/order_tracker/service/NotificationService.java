package cbd.order_tracker.service;

import cbd.order_tracker.model.OrderExecutionStatus;
import cbd.order_tracker.model.OrderRecord;
import cbd.order_tracker.model.OrderStatus;
import cbd.order_tracker.model.dto.request.NotificationPreferenceReqDto;
import cbd.order_tracker.model.dto.response.NotificationDto;
import cbd.order_tracker.model.dto.response.NotificationPreferenceDto;
import cbd.order_tracker.model.dto.response.PageableResponse;
import cbd.order_tracker.model.dto.response.UnreadCountDto;

import java.util.List;

/**
 * In-app order change notifications. The notify methods are called by the order service inside its
 * own transaction (a rolled-back change notifies nobody); the rest serve the current user, who is
 * always taken from the security context.
 */
public interface NotificationService {

	/** A customer submitted an extension request; historyId is its PENDING row. */
	void notifyExtensionRequested(OrderRecord order, Long historyId);

	/** The current user moved the order forward; historyId is the row of the new status. */
	void notifyStatusChanged(OrderRecord order, OrderStatus fromStatus, OrderStatus toStatus, Long historyId);

	/** The current user changed the order's execution status (pause, resume, cancel, archive, restore). */
	void notifyExecutionStatusChanged(OrderRecord order, OrderExecutionStatus fromExecutionStatus,
			OrderExecutionStatus executionStatus, Long historyId);

	/** The current user combined extensions into this main order; historyId is the COMBINED row. */
	void notifyExtensionsCombined(OrderRecord mainOrder, Long historyId);

	PageableResponse<NotificationDto> list(Integer page, Integer perPage, boolean unreadOnly);

	UnreadCountDto unreadCount();

	void setRead(Long id, boolean read);

	void markAllRead();

	void delete(Long id);

	/** Deletes the current user's read notifications; only readOnly=true is supported. */
	void deleteAll(boolean readOnly);

	List<NotificationPreferenceDto> getPreferences();

	List<NotificationPreferenceDto> updatePreferences(List<NotificationPreferenceReqDto> preferences);

	/** Deletes every notification older than the retention period; returns how many. */
	int purgeExpired();
}
