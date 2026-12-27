package cbd.order_tracker.model;

import cbd.order_tracker.model.dto.request.PaymentRequestDto;
import cbd.order_tracker.model.dto.request.OrderExtensionReqDto;
import cbd.order_tracker.model.dto.request.OrderRequestDto;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.SQLRestriction;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Data
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@Entity
@DynamicUpdate
@SQLRestriction("deleted = false")
public class OrderRecord {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@EqualsAndHashCode.Include
	private Long id;

	private String name;
	private String description;
	private String note;

	@Column(name = "internal_note", nullable = false, columnDefinition = "boolean default false")
	private Boolean internalNote;

	@Column(name = "planned_ending_date", columnDefinition = "DATE")
	private LocalDate plannedEndingDate;

	@Column(name = "late_alerted_for", columnDefinition = "DATE", insertable = false, updatable = false)
	private LocalDate lateAlertedFor;

	@Column(name = "at_risk_alerted_for", columnDefinition = "DATE", insertable = false, updatable = false)
	private LocalDate atRiskAlertedFor;

	private String trackingId;
	private String pausingComment;
	private LocalDateTime creationTime;
	private boolean deleted = false;

	@Column(name = "legal_entity", nullable = false)
	private boolean legalEntity;

	@Column(precision = 19, scale = 4)
	private BigDecimal acquisitionCost;

	@Column(precision = 19, scale = 4)
	private BigDecimal salePrice;

	@Column(precision = 19, scale = 4)
	private BigDecimal salePriceWithTax;

	@Column(precision = 19, scale = 4)
	private BigDecimal priceDifference;

	@Column(precision = 19, scale = 4)
	private BigDecimal amountPaid;

	@Column(precision = 19, scale = 4)
	private BigDecimal amountLeftToPay;

	@Column(precision = 19, scale = 4)
	private BigDecimal amountLeftToPayWithTax;

	private LocalDateTime dateWhenMovedToDone;
	private String postalCode;
	private String postalService;

	@Column(name = "print_files_url", length = 2048)
	private String printFilesUrl;

	@Enumerated(EnumType.STRING)
	@Column(length = 32)
	private OrderStatus status;

	@Column(length = 32, columnDefinition = "varchar(32) default 'MEDIUM'")
	@Enumerated(EnumType.STRING)
	private OrderPriority priority;

	@Enumerated(EnumType.STRING)
	private OrderExecutionStatus executionStatus;

	@OneToMany(mappedBy = "order", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
	private List<OrderStatusHistory> statusHistory;

	@OneToMany(mappedBy = "order", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
	private List<Payment> payments;

	private ContactInfo contactInfo;

	@Column(name = "extension", nullable = false)
	private Boolean extension = false;

	@Column(name = "customer_order", nullable = false)
	@ColumnDefault("false")
	private boolean customerOrder;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "tenant_id")
	@JsonIgnore
	private Tenant tenant;

	@ElementCollection(fetch = FetchType.EAGER)
	@CollectionTable(name = "order_alias_ids", joinColumns = @JoinColumn(name = "order_id"))
	@Column(name = "alias_id")
	private List<String> aliasIds = new ArrayList<>();

	public OrderRecord() {
	}

	@PrePersist
	void defaultInternalNote() {
		if (internalNote == null) {
			internalNote = false;
		}
	}

	public OrderRecord(OrderExtensionReqDto extensionReqDto) {
		this(extensionReqDto.getName(), extensionReqDto.getDescription(), extensionReqDto.getContactInfo());
		this.extension = true;
	}

	public static OrderRecord customerOrder(String name, String description, ContactInfo contactInfo) {
		OrderRecord order = new OrderRecord(name, description, contactInfo);
		order.customerOrder = true;
		return order;
	}

	private OrderRecord(String name, String description, ContactInfo contactInfo) {
		this.name = name;
		this.description = description;
		this.contactInfo = contactInfo;
		this.trackingId = UUID.randomUUID().toString().substring(0, 8);
		this.creationTime = LocalDateTime.now();

		this.executionStatus = OrderExecutionStatus.ACTIVE;
		this.status = OrderStatus.PENDING;
		this.acquisitionCost = BigDecimal.ZERO;
		this.statusHistory = new ArrayList<>();
		this.payments = new ArrayList<>();
		this.amountPaid = BigDecimal.ZERO;
		this.salePrice = BigDecimal.ZERO;
		this.salePriceWithTax = BigDecimal.ZERO;
		this.amountLeftToPay = BigDecimal.ZERO;
		this.amountLeftToPayWithTax = BigDecimal.ZERO;
		this.priority = OrderPriority.MEDIUM;
		this.dateWhenMovedToDone = null;
		this.postalCode = null;
		this.postalService = null;

		addStatusHistory(status, null, null);
	}

	public OrderRecord(OrderRequestDto order) {
		this.name = order.getName();
		this.description = order.getDescription();
		this.note = order.getNote();
		this.internalNote = Boolean.TRUE.equals(order.getInternalNote());
		this.plannedEndingDate = order.getPlannedEndingDate();
		this.trackingId = UUID.randomUUID().toString().substring(0, 8);
		this.legalEntity = order.isLegalEntity();
		this.acquisitionCost = order.getAcquisitionCost();
		this.salePrice = order.getSalePrice();
		this.salePriceWithTax = order.getSalePrice().multiply(BigDecimal.valueOf(1.2));
		this.priceDifference = order.getSalePrice().subtract(acquisitionCost);
		this.amountPaid = BigDecimal.ZERO;
		this.amountLeftToPay = order.getSalePrice();
		this.amountLeftToPayWithTax = salePriceWithTax;
		this.creationTime = LocalDateTime.now();
		this.status = OrderStatus.DESIGN;
		this.priority = order.getPriority();
		this.executionStatus = OrderExecutionStatus.ACTIVE;
		this.statusHistory = new ArrayList<>();
		this.payments = new ArrayList<>();
		this.dateWhenMovedToDone = null;
		this.postalCode = null;
		this.postalService = null;
		addStatusHistory(status, null, null);
	}


	public boolean editableByCustomer() {
		return Boolean.TRUE.equals(extension) && pendingAndOpen();
	}

	public boolean editableAsCustomerOrder() {
		return customerOrder && pendingAndOpen();
	}

	private boolean pendingAndOpen() {
		return status == OrderStatus.PENDING
				&& (executionStatus == OrderExecutionStatus.ACTIVE || executionStatus == OrderExecutionStatus.PAUSED);
	}

	public boolean awaitsApproval() {
		return customerOrder && status == OrderStatus.PENDING;
	}

	public OrderStatus nextStage() {
		return awaitsApproval() ? OrderStatus.DESIGN : status.next();
	}

	public void nextStatus(String postalCode, String postalService, String printFilesUrl) {
		this.status = nextStage();
		String historyPrintFilesUrl = null;
		if(status.equals(OrderStatus.SHIPPED)) {
			this.postalService = postalService;
			this.postalCode = postalCode;
		} else if(status.equals(OrderStatus.DONE)) {
			this.dateWhenMovedToDone = LocalDateTime.now();
		} else if(status.equals(OrderStatus.PRINT_READY)) {
			this.printFilesUrl = printFilesUrl;
			historyPrintFilesUrl = printFilesUrl;
		}
		addStatusHistory(status, postalCode, postalService);
		statusHistory.get(statusHistory.size() - 1).setPrintFilesUrl(historyPrintFilesUrl);
	}

	private void addStatusHistory(OrderStatus newStatus, String postalCode, String postalService) {
		statusHistory.add(new OrderStatusHistory(this, newStatus, postalCode, postalService));
	}

	public void addExecutionStatusHistory(OrderExecutionStatus executionStatus, String comment) {
		statusHistory.add(new OrderStatusHistory(this, executionStatus, comment));
	}

	public void addCombinedHistory(List<String> relatedOrderNames) {
		statusHistory.add(new OrderStatusHistory(this, OrderHistoryEventType.COMBINED, relatedOrderNames));
	}

	public void addPayment(PaymentRequestDto payment) {
		Payment newPayment = new Payment(this, payment);
		this.payments.add(newPayment);
		this.amountPaid = this.amountPaid.add(newPayment.getAmount());
		this.amountLeftToPay = this.salePrice.subtract(this.amountPaid);
		this.amountLeftToPayWithTax = this.salePriceWithTax.subtract(this.amountPaid);
	}


}
