package cbd.order_tracker.model.dto.response;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class DeadlineCountsDto {
	private long late;
	private long atRisk;
}
