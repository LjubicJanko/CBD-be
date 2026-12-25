package cbd.order_tracker.model.dto.request;

import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public class CreateOrderRequestDto extends OrderRequestDto {

	@NotNull
	@Override
	public BigDecimal getSalePrice() {
		return super.getSalePrice();
	}
}
