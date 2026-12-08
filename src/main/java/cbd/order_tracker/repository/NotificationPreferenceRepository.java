package cbd.order_tracker.repository;

import cbd.order_tracker.model.NotificationPreference;
import cbd.order_tracker.model.NotificationType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface NotificationPreferenceRepository
		extends JpaRepository<NotificationPreference, NotificationPreference.Key> {

	List<NotificationPreference> findByUserId(Integer userId);

	/** Users of the tenant who switched the type off. */
	@Query("SELECT p.userId FROM NotificationPreference p WHERE p.type = :type AND p.enabled = false " +
			"AND p.userId IN (SELECT u.id FROM User u WHERE u.tenant.id = :tenantId)")
	List<Integer> findDisabledUserIds(@Param("tenantId") Long tenantId, @Param("type") NotificationType type);
}
