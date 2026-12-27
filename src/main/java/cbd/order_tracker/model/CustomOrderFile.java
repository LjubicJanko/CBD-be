package cbd.order_tracker.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

@Data
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@Entity
@Table(name = "custom_order_file", uniqueConstraints = @UniqueConstraint(
		name = "uq_custom_order_file", columnNames = {"order_id", "kind"}))
public class CustomOrderFile {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@EqualsAndHashCode.Include
	private Long id;

	@Column(name = "order_id", nullable = false)
	private Long orderId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 16)
	private FileKind kind;

	@Column(name = "content_type", nullable = false, length = 64)
	private String contentType;

	@Column(name = "size_bytes", nullable = false)
	private int sizeBytes;

	@Lob
	@ToString.Exclude
	@Column(nullable = false, columnDefinition = "LONGBLOB")
	private byte[] bytes;
}
