package cbd.order_tracker.model.dto.response;

import cbd.order_tracker.model.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
public class OrderDTO {

	private Long id;
	private String name;
	private String description;
	private String note;
	private Boolean internalNote;
	private LocalDate plannedEndingDate;
	private DeadlineStatus deadlineStatus;
	private String pausingComment;
	private OrderStatus status;
	private OrderPriority priority;
	private OrderExecutionStatus executionStatus;
	private String trackingId;
	private List<OrderStatusHistoryDTO> statusHistory;

	private List<PaymentDto> payments;

	private boolean isLegalEntity;

	private BigDecimal acquisitionCost;
	private BigDecimal salePrice;
	private BigDecimal salePriceWithTax;
	private BigDecimal priceDifference;
	private BigDecimal amountPaid;
	private BigDecimal amountLeftToPay;

	private String postalCode;
	private String postalService;
	private String printFilesUrl;

	private ContactInfo contactInfo;
	private Boolean extension;
	private boolean customerOrder;
	private CustomOrderDto customOrder;
}
