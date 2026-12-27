package cbd.order_tracker.model.dto.response;

import cbd.order_tracker.model.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public class OrderOverviewDto {

	private Long id;
	private String name;
	private String description;
	private LocalDate plannedEndingDate;
	private DeadlineStatus deadlineStatus;
	private LocalDateTime dateWhenMovedToDone;
	private OrderStatus status;
	private OrderPriority priority;
	private OrderExecutionStatus executionStatus;
	private BigDecimal amountLeftToPay;
	private String postalCode;
	private String postalService;
	private String printFilesUrl;
	private boolean extension;
	private boolean customerOrder;

	public OrderOverviewDto() {
	}

	public OrderOverviewDto(OrderRecord orderRecord) {
		this.id = orderRecord.getId();
		this.name = orderRecord.getName();
		this.description = orderRecord.getDescription();
		this.plannedEndingDate = orderRecord.getPlannedEndingDate();

		this.status = orderRecord.getStatus();
		this.priority = orderRecord.getPriority();
		this.executionStatus = orderRecord.getExecutionStatus();

		this.dateWhenMovedToDone = orderRecord.getDateWhenMovedToDone();
		this.postalCode = orderRecord.getPostalCode();
		this.postalService = orderRecord.getPostalService();
		this.printFilesUrl = orderRecord.getPrintFilesUrl();

		BigDecimal priceForCalculation = orderRecord.isLegalEntity() ? orderRecord.getSalePriceWithTax() : orderRecord.getSalePrice();
		BigDecimal amountLefToPay = priceForCalculation.subtract(orderRecord.getAmountPaid());
		this.setAmountLeftToPay(amountLefToPay);
		this.extension = Boolean.TRUE.equals(orderRecord.getExtension());
		this.customerOrder = orderRecord.isCustomerOrder();
		this.deadlineStatus = DeadlineStatus.of(plannedEndingDate, status, executionStatus, DeadlineStatus.today());
	}

	public OrderOverviewDto(
			Long id,
			String name,
			String description,
			LocalDate plannedEndingDate,
			OrderStatus status,
			OrderPriority priority,
			OrderExecutionStatus executionStatus,
			LocalDateTime dateWhenMovedToDone,
			String postalCode,
			String postalService,
			BigDecimal salePrice,
			BigDecimal salePriceWithTax,
			boolean legalEntity,
			BigDecimal amountPaid,
			Boolean extension,
			String printFilesUrl,
			boolean customerOrder
	) {
		this.customerOrder = customerOrder;
		this.id = id;
		this.name = name;
		this.description = description;
		this.plannedEndingDate = plannedEndingDate;
		this.status = status;
		this.priority = priority;
		this.executionStatus = executionStatus;
		this.dateWhenMovedToDone = dateWhenMovedToDone;
		this.postalCode = postalCode;
		this.postalService = postalService;
		this.printFilesUrl = printFilesUrl;
		this.extension = Boolean.TRUE.equals(extension);

		BigDecimal priceForCalculation = legalEntity ? salePriceWithTax : salePrice;
		BigDecimal amountLeftToPay = priceForCalculation.subtract(amountPaid);
		this.setAmountLeftToPay(amountLeftToPay);
		this.deadlineStatus = DeadlineStatus.of(plannedEndingDate, status, executionStatus, DeadlineStatus.today());
	}


	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public LocalDate getPlannedEndingDate() {
		return plannedEndingDate;
	}

	public void setPlannedEndingDate(LocalDate plannedEndingDate) {
		this.plannedEndingDate = plannedEndingDate;
	}

	public DeadlineStatus getDeadlineStatus() {
		return deadlineStatus;
	}

	public OrderStatus getStatus() {
		return status;
	}

	public void setStatus(OrderStatus status) {
		this.status = status;
	}

	public OrderPriority getPriority() {
		return priority;
	}

	public void setPriority(OrderPriority priority) {
		this.priority = priority;
	}

	public OrderExecutionStatus getExecutionStatus() {
		return executionStatus;
	}

	public void setExecutionStatus(OrderExecutionStatus executionStatus) {
		this.executionStatus = executionStatus;
	}

	public LocalDateTime getDateWhenMovedToDone() {
		return dateWhenMovedToDone;
	}

	public void setDateWhenMovedToDone(LocalDateTime dateWhenMovedToDone) {
		this.dateWhenMovedToDone = dateWhenMovedToDone;
	}

	public BigDecimal getAmountLeftToPay() {
		return amountLeftToPay;
	}

	public void setAmountLeftToPay(BigDecimal amountLeftToPay) {
		this.amountLeftToPay = amountLeftToPay;
	}

	public String getPostalCode() {
		return postalCode;
	}

	public void setPostalCode(String postalCode) {
		this.postalCode = postalCode;
	}

	public String getPostalService() {
		return postalService;
	}

	public void setPostalService(String postalService) {
		this.postalService = postalService;
	}

	public String getPrintFilesUrl() {
		return printFilesUrl;
	}

	public void setPrintFilesUrl(String printFilesUrl) {
		this.printFilesUrl = printFilesUrl;
	}

	public boolean isExtension() {
		return extension;
	}

	public void setExtension(boolean extension) {
		this.extension = extension;
	}

	public boolean isCustomerOrder() {
		return customerOrder;
	}

	public void setCustomerOrder(boolean customerOrder) {
		this.customerOrder = customerOrder;
	}
}
