package cbd.order_tracker.model.dto.request;

import cbd.order_tracker.model.PaymentMethod;

import java.math.BigDecimal;
import java.time.LocalDate;

public class PaymentRequestDto {

	private String payer; // For individual: name and surname, for legal entity: company name
	private BigDecimal amount; // Amount in RSD
	private LocalDate paymentDate; // Payment date, defaults to today
	private PaymentMethod paymentMethod; // Payment method options: Account, Cash, Invoice, CASH_ON_DELIVERY
	private String note;

	public PaymentRequestDto() {
	}

	public PaymentRequestDto(String payer, BigDecimal amount, LocalDate paymentDate, PaymentMethod paymentMethod, String note) {
		this.payer = payer;
		this.amount = amount;
		this.paymentDate = paymentDate;
		this.paymentMethod = paymentMethod;
		this.note = note;
	}

	public String getPayer() {
		return payer;
	}

	public void setPayer(String payer) {
		this.payer = payer;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public void setAmount(BigDecimal amount) {
		this.amount = amount;
	}

	public LocalDate getPaymentDate() {
		return paymentDate;
	}

	public void setPaymentDate(LocalDate paymentDate) {
		this.paymentDate = paymentDate;
	}

	public PaymentMethod getPaymentMethod() {
		return paymentMethod;
	}

	public void setPaymentMethod(PaymentMethod paymentMethod) {
		this.paymentMethod = paymentMethod;
	}

	public String getNote() {
		return note;
	}

	public void setNote(String note) {
		this.note = note;
	}
}
