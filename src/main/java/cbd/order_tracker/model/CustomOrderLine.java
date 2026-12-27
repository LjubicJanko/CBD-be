package cbd.order_tracker.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

@Data
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@Entity
@Table(name = "custom_order_line")
public class CustomOrderLine {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@EqualsAndHashCode.Include
	private Long id;

	@ToString.Exclude
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "design_id", nullable = false)
	private CustomOrderDesign design;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 8)
	private GarmentSize size;

	@Column(nullable = false)
	private int quantity;

	@Column(name = "player_name", length = 20)
	private String playerName;

	@Column(length = 2)
	private String number;
}
