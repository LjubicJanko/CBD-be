package cbd.order_tracker.model.dto.request;

import lombok.Data;

/** Optional fields of {@code POST /api/orders/changeStatus/{id}}; which ones apply depends on the next status. */
@Data
public class ChangeStatusRequestDto {
	private String closingComment;
	private String postalCode;
	private String postalService;
	private String printFilesUrl;
}
