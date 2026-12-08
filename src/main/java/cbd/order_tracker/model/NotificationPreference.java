package cbd.order_tracker.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/** A user's on/off switch for one notification type. No row means the type is enabled. */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "notification_preference")
@IdClass(NotificationPreference.Key.class)
public class NotificationPreference {

	@Id
	@Column(name = "user_id", nullable = false)
	private Integer userId;

	@Id
	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 40)
	private NotificationType type;

	@Column(nullable = false)
	private boolean enabled;

	@Data
	@NoArgsConstructor
	@AllArgsConstructor
	public static class Key implements Serializable {
		private Integer userId;
		private NotificationType type;
	}
}
