package cbd.order_tracker.model.dto.request;

import cbd.order_tracker.model.NotificationType;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class NotificationPreferenceReqDto {
	@NotNull
	private NotificationType type;

	@NotNull
	private Boolean enabled;
}
