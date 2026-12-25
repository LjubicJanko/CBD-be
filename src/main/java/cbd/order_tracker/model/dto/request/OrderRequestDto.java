package cbd.order_tracker.model.dto.request;

import cbd.order_tracker.model.OrderPriority;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
public class OrderRequestDto {
	private String name;
	private String description;
	private String note;
	/** Omitted on update means "keep the stored value". */
	private Boolean internalNote;
	private LocalDate plannedEndingDate;
	private boolean legalEntity;
	@NotNull
	private BigDecimal acquisitionCost;
	private BigDecimal salePrice;
	private OrderPriority priority;
}
