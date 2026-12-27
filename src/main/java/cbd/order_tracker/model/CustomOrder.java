package cbd.order_tracker.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.hibernate.annotations.BatchSize;

import java.util.ArrayList;
import java.util.List;

@Data
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@Entity
@Table(name = "custom_order")
public class CustomOrder {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@EqualsAndHashCode.Include
	private Long id;

	@ToString.Exclude
	@OneToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "order_id", nullable = false, unique = true)
	private OrderRecord order;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 16)
	private Sport sport;

	@Enumerated(EnumType.STRING)
	@Column(name = "item_type", nullable = false, length = 16)
	private ItemType itemType;

	@Enumerated(EnumType.STRING)
	@Column(name = "design_type", nullable = false, length = 16)
	private DesignType designType;

	@Column(name = "design_brief", length = 2000)
	private String designBrief;

	@Column(name = "print_team_name", nullable = false)
	private boolean printTeamName;

	@OneToMany(mappedBy = "customOrder", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("id")
	@BatchSize(size = 100)
	private List<CustomOrderDesign> designs = new ArrayList<>();
}
