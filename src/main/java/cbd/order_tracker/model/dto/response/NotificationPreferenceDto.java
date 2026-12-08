package cbd.order_tracker.model.dto.response;

import cbd.order_tracker.model.NotificationType;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class NotificationPreferenceDto {
	private NotificationType type;
	private boolean enabled;
}
