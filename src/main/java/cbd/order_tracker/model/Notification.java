package cbd.order_tracker.model;

import jakarta.persistence.*;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@Entity
@Table(name = "notification")
public class Notification {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "tenant_id", nullable = false)
	private Long tenantId;

	@Column(name = "user_id", nullable = false)
	private Integer userId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 40)
	private NotificationType type;

	@Column(name = "order_id", nullable = false)
	private Long orderId;

	@Column(name = "order_name")
	private String orderName;

	@Column(name = "history_id")
	private Long historyId;

	@Enumerated(EnumType.STRING)
	@Column(name = "actor_type", nullable = false, length = 16)
	private NotificationActorType actorType;

	@Column(name = "actor_name")
	private String actorName;

	@Enumerated(EnumType.STRING)
	@Column(name = "from_status", length = 32)
	private OrderStatus fromStatus;

	@Enumerated(EnumType.STRING)
	@Column(name = "to_status", length = 32)
	private OrderStatus toStatus;

	@Enumerated(EnumType.STRING)
	@Column(name = "from_execution_status", length = 32)
	private OrderExecutionStatus fromExecutionStatus;

	@Enumerated(EnumType.STRING)
	@Column(name = "execution_status", length = 32)
	private OrderExecutionStatus executionStatus;

	@Column(name = "due_date", columnDefinition = "DATE")
	private LocalDate dueDate;

	@Column(name = "read_at")
	private LocalDateTime readAt;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;
}
