package cbd.order_tracker.model.dto.request;

import cbd.order_tracker.model.PaymentMethod;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Body of {@code PUT /api/orders/editPayment/{orderId}}: the payment to change, by id, with its new values. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class EditPaymentRequestDto {
	private Long id;
	private String payer;
	private BigDecimal amount;
	private LocalDate paymentDate;
	private PaymentMethod paymentMethod;
	private String note;
}
