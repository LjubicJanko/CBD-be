package cbd.order_tracker.model.dto.response;

import cbd.order_tracker.model.OrderExecutionStatus;
import cbd.order_tracker.model.OrderRecord;
import cbd.order_tracker.model.OrderStatus;
import cbd.order_tracker.model.OrderStatusHistory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OrderTrackingDTOTest {

	private static final LocalDateTime STORED_DONE = LocalDateTime.of(2026, 11, 20, 14, 30);

	@Test
	void doneOrderWithAStoredCompletionDate() {
		OrderRecord order = order(OrderStatus.DONE, STORED_DONE, history(OrderStatus.DONE, STORED_DONE));

		OrderTrackingDTO dto = new OrderTrackingDTO(order);

		assertThat(dto.getDateWhenMovedToDone()).isEqualTo(STORED_DONE);
	}

	@Test
	void doneOrderWithoutAStoredDateFallsBackToTheLatestDoneHistoryEntry() {
		OrderRecord order = order(OrderStatus.DONE, null,
				history(OrderStatus.DONE, LocalDateTime.of(2026, 11, 10, 10, 0)),
				history(OrderStatus.DESIGN, LocalDateTime.of(2026, 11, 1, 8, 0)),
				history(OrderStatus.DONE, LocalDateTime.of(2026, 11, 25, 9, 0)),
				history(OrderStatus.SHIPPED, LocalDateTime.of(2026, 11, 24, 12, 0)),
				history(OrderStatus.DONE, LocalDateTime.of(2026, 11, 15, 11, 0)));

		OrderTrackingDTO dto = new OrderTrackingDTO(order);

		assertThat(dto.getDateWhenMovedToDone()).isEqualTo(LocalDateTime.of(2026, 11, 25, 9, 0));
	}

	@Test
	void doneHistoryEntriesWithANullCreationTimeAreSkipped() {
		OrderRecord order = order(OrderStatus.DONE, null,
				history(OrderStatus.DONE, LocalDateTime.of(2026, 11, 10, 10, 0)),
				history(OrderStatus.DONE, null));

		OrderTrackingDTO dto = new OrderTrackingDTO(order);

		assertThat(dto.getDateWhenMovedToDone()).isEqualTo(LocalDateTime.of(2026, 11, 10, 10, 0));
	}

	@Test
	void storedCompletionDateTakesPrecedenceOverHistory() {
		OrderRecord order = order(OrderStatus.DONE, STORED_DONE,
				history(OrderStatus.DONE, LocalDateTime.of(2026, 11, 25, 9, 0)));

		OrderTrackingDTO dto = new OrderTrackingDTO(order);

		assertThat(dto.getDateWhenMovedToDone()).isEqualTo(STORED_DONE);
	}

	@Test
	void doneOrderWithNoUsableCompletionDate() {
		OrderRecord order = order(OrderStatus.DONE, null,
				history(OrderStatus.SHIPPED, LocalDateTime.of(2026, 11, 24, 12, 0)),
				executionHistory(LocalDateTime.of(2026, 11, 26, 12, 0)));

		OrderTrackingDTO dto = new OrderTrackingDTO(order);

		assertThat(dto.getDateWhenMovedToDone()).isNull();
	}

	@Test
	void doneOrderWhoseDoneHistoryEntriesAllLackACreationTime() {
		OrderRecord order = order(OrderStatus.DONE, null, history(OrderStatus.DONE, null), history(OrderStatus.DONE, null));

		OrderTrackingDTO dto = new OrderTrackingDTO(order);

		assertThat(dto.getDateWhenMovedToDone()).isNull();
	}

	@ParameterizedTest
	@EnumSource(value = OrderStatus.class, names = "DONE", mode = EnumSource.Mode.EXCLUDE)
	void nonDoneOrderNeverReportsACompletionDate(OrderStatus status) {
		OrderRecord order = order(status, STORED_DONE, history(OrderStatus.DONE, STORED_DONE), history(status, STORED_DONE));

		OrderTrackingDTO dto = new OrderTrackingDTO(order);

		assertThat(dto.getDateWhenMovedToDone()).isNull();
	}

	@ParameterizedTest
	@EnumSource(OrderExecutionStatus.class)
	void completionDateDoesNotDependOnExecutionStatus(OrderExecutionStatus executionStatus) {
		OrderRecord order = order(OrderStatus.DONE, STORED_DONE, history(OrderStatus.DONE, STORED_DONE));
		order.setExecutionStatus(executionStatus);

		OrderTrackingDTO dto = new OrderTrackingDTO(order);

		assertThat(dto.getDateWhenMovedToDone()).isEqualTo(STORED_DONE);
	}

	@ParameterizedTest
	@CsvSource(nullValues = "none", value = {
			"true, PENDING, ACTIVE, true",
			"true, PENDING, PAUSED, true",
			"true, PENDING, CANCELED, false",
			"true, PENDING, ARCHIVED, false",
			"true, PENDING, none, false",
			"false, PENDING, ACTIVE, false",
			"false, PENDING, PAUSED, false"
	})
	void editableOnlyForAPendingRequestThatIsActiveOrPaused(boolean extension, OrderStatus status,
			OrderExecutionStatus executionStatus, boolean editable) {
		assertThat(trackingOf(extension, status, executionStatus).isEditable()).isEqualTo(editable);
	}

	@ParameterizedTest
	@EnumSource(value = OrderStatus.class, names = "PENDING", mode = EnumSource.Mode.EXCLUDE)
	void neverEditableAfterPending(OrderStatus status) {
		for (OrderExecutionStatus executionStatus : OrderExecutionStatus.values()) {
			assertThat(trackingOf(true, status, executionStatus).isEditable()).isFalse();
		}
	}

	private static OrderTrackingDTO trackingOf(boolean extension, OrderStatus status,
			OrderExecutionStatus executionStatus) {
		OrderRecord order = order(status, null, history(status, STORED_DONE));
		order.setExtension(extension);
		order.setExecutionStatus(executionStatus);
		return new OrderTrackingDTO(order);
	}

	@Test
	void otherTrackingFieldsAreUnchanged() {
		LocalDateTime shippedAt = LocalDateTime.of(2026, 11, 24, 12, 0);
		OrderStatusHistory shipped = history(OrderStatus.SHIPPED, shippedAt);
		shipped.setPostalCode("RR123");
		shipped.setPostalService("Post Express");
		OrderRecord order = order(OrderStatus.SHIPPED, null, history(OrderStatus.DESIGN, LocalDateTime.of(2026, 11, 1, 8, 0)), shipped);
		order.setSalePrice(new BigDecimal("100"));
		order.setSalePriceWithTax(new BigDecimal("120"));
		order.setAmountPaid(new BigDecimal("30"));

		OrderTrackingDTO dto = new OrderTrackingDTO(order);

		assertThat(dto.getPostalCode()).isEqualTo("RR123");
		assertThat(dto.getPostalService()).isEqualTo("Post Express");
		assertThat(dto.getLastUpdatedDate()).isEqualTo(shippedAt);
		assertThat(dto.getAmountLeftToPay()).isEqualByComparingTo("70");
		assertThat(dto.getAmountLeftToPayWithTax()).isEqualByComparingTo("90");
		assertThat(dto.getDateWhenMovedToDone()).isNull();
	}

	private static OrderRecord order(OrderStatus status, LocalDateTime dateWhenMovedToDone, OrderStatusHistory... history) {
		OrderRecord order = new OrderRecord();
		order.setId(1L);
		order.setTrackingId("abc");
		order.setStatus(status);
		order.setExecutionStatus(OrderExecutionStatus.ACTIVE);
		order.setDateWhenMovedToDone(dateWhenMovedToDone);
		order.setSalePrice(BigDecimal.ZERO);
		order.setSalePriceWithTax(BigDecimal.ZERO);
		order.setAmountPaid(BigDecimal.ZERO);
		order.setStatusHistory(new ArrayList<>(List.of(history)));
		return order;
	}

	private static OrderStatusHistory history(OrderStatus status, LocalDateTime creationTime) {
		OrderStatusHistory entry = new OrderStatusHistory();
		entry.setStatus(status);
		entry.setCreationTime(creationTime);
		return entry;
	}

	private static OrderStatusHistory executionHistory(LocalDateTime creationTime) {
		OrderStatusHistory entry = new OrderStatusHistory();
		entry.setExecutionStatus(OrderExecutionStatus.PAUSED);
		entry.setCreationTime(creationTime);
		return entry;
	}
}
