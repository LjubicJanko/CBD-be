package cbd.order_tracker.repository;

import cbd.order_tracker.model.CustomOrderFile;
import cbd.order_tracker.model.FileKind;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface CustomOrderFileRepository extends JpaRepository<CustomOrderFile, Long> {
	Optional<CustomOrderFile> findByOrderIdAndKind(Long orderId, FileKind kind);

	interface StoredKind {
		Long getOrderId();

		FileKind getKind();
	}

	@Query("SELECT f.orderId AS orderId, f.kind AS kind FROM CustomOrderFile f WHERE f.orderId IN :orderIds")
	List<StoredKind> findKinds(@Param("orderIds") Collection<Long> orderIds);
}
