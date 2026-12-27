package cbd.order_tracker.repository;

import cbd.order_tracker.model.CustomOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface CustomOrderRepository extends JpaRepository<CustomOrder, Long> {
	Optional<CustomOrder> findByOrderId(Long orderId);

	List<CustomOrder> findByOrderIdIn(Collection<Long> orderIds);
}
