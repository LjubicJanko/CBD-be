package cbd.order_tracker.model.dto.response;

import cbd.order_tracker.model.ContactInfo;
import cbd.order_tracker.model.OrderExecutionStatus;
import cbd.order_tracker.model.OrderRecord;
import cbd.order_tracker.model.OrderStatus;
import cbd.order_tracker.model.OrderStatusHistory;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@Data
public class OrderTrackingDTO {

	private Long id;
	private String trackingId;
	private String name;
	private String description;
	private LocalDate plannedEndingDate;
	private LocalDateTime lastUpdatedDate;
	private OrderStatus status;
	private boolean isLegalEntity;
	private BigDecimal amountLeftToPay;
	private BigDecimal amountLeftToPayWithTax;
	private String postalCode;
	private String postalService;
	private boolean extension;
	private ContactInfo contactInfo;
	private List<String> aliasIds;
	private LocalDateTime dateWhenMovedToDone;
	private boolean editable;
	private boolean customerOrder;
	private CustomOrderDto customOrder;
	private OrderExecutionStatus executionStatus;

	public OrderTrackingDTO() {
	}

	public OrderTrackingDTO(OrderRecord orderRecord) {
		this.id = orderRecord.getId();
		this.trackingId = orderRecord.getTrackingId();
		this.name = orderRecord.getName();
		this.description = orderRecord.getDescription();
		this.plannedEndingDate = orderRecord.getPlannedEndingDate();
		List<OrderStatusHistory> statusHistory = orderRecord.getStatusHistory();
		OrderStatusHistory lastItem = statusHistory.get(statusHistory.size() - 1);
		this.lastUpdatedDate = lastItem.getCreationTime();
		this.status = orderRecord.getStatus();
		this.isLegalEntity = orderRecord.isLegalEntity();
		this.amountLeftToPay = orderRecord.getSalePrice().subtract(orderRecord.getAmountPaid());
		this.amountLeftToPayWithTax = orderRecord.getSalePriceWithTax().subtract(orderRecord.getAmountPaid());
		this.extension = orderRecord.getExtension();
		this.contactInfo = orderRecord.getContactInfo();
		this.aliasIds = orderRecord.getAliasIds();
		if (orderRecord.getStatus() == OrderStatus.SHIPPED) {
			var history = orderRecord.getStatusHistory();
			var lastStatusHistoryChange = history.get(history.size() - 1);
			this.postalCode = lastStatusHistoryChange.getPostalCode();
			this.postalService = lastStatusHistoryChange.getPostalService();
		}
		this.dateWhenMovedToDone = resolveDateWhenMovedToDone(orderRecord);
		this.editable = orderRecord.editableByCustomer();
		this.customerOrder = orderRecord.isCustomerOrder();
	}

	private static LocalDateTime resolveDateWhenMovedToDone(OrderRecord orderRecord) {
		if (orderRecord.getStatus() != OrderStatus.DONE) {
			return null;
		}
		if (orderRecord.getDateWhenMovedToDone() != null) {
			return orderRecord.getDateWhenMovedToDone();
		}
		return orderRecord.getStatusHistory().stream()
				.filter(entry -> entry.getStatus() == OrderStatus.DONE)
				.map(OrderStatusHistory::getCreationTime)
				.filter(Objects::nonNull)
				.max(Comparator.naturalOrder())
				.orElse(null);
	}

}
