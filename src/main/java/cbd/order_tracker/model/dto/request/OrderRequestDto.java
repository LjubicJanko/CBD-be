package cbd.order_tracker.model.dto.request;

import cbd.order_tracker.model.OrderPriority;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Body of {@code POST /api/orders/create} and {@code PUT /api/orders/{id}}. Only the fields a
 * client may set: status, balances, tracking id, print-files link, tenant etc. are server-owned,
 * so they are not here and any such JSON property is ignored.
 */
@Data
public class OrderRequestDto {
	private String name;
	private String description;
	private String note;
	/** Omitted on update means "keep the stored value". */
	private Boolean internalNote;
	private LocalDate plannedEndingDate;
	private boolean legalEntity;
	private BigDecimal acquisitionCost;
	@NotNull
	private BigDecimal salePrice;
	private OrderPriority priority;
}
