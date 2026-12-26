package cbd.order_tracker.model.dto.request;

import cbd.order_tracker.model.OrderStatus;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class ChangeStatusRequestDto {
	private String closingComment;
	private String postalCode;
	private String postalService;
	private String printFilesUrl;
	@NotNull
	private OrderStatus expectedStatus;
}
