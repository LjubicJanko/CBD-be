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
@Table(name = "custom_order_design", uniqueConstraints = @UniqueConstraint(
		name = "uq_custom_order_design", columnNames = {"custom_order_id", "variant", "kit_role"}))
public class CustomOrderDesign {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@EqualsAndHashCode.Include
	private Long id;

	@ToString.Exclude
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "custom_order_id", nullable = false)
	private CustomOrder customOrder;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 16)
	private DesignVariant variant;

	@Enumerated(EnumType.STRING)
	@Column(name = "kit_role", nullable = false, length = 16)
	private KitRole kitRole;

	@Column(name = "template_key", length = 50)
	private String templateKey;

	@Column(name = "template_name", length = 100)
	private String templateName;

	@OneToMany(mappedBy = "design", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("id")
	@BatchSize(size = 100)
	private List<CustomOrderLine> lines = new ArrayList<>();
}
