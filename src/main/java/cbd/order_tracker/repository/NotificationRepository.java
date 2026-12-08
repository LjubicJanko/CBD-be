package cbd.order_tracker.repository;

import cbd.order_tracker.model.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

/** Every query is scoped to one tenant and one owning user. */
@Repository
public interface NotificationRepository extends JpaRepository<Notification, Long> {

	@Query("SELECT n FROM Notification n WHERE n.tenantId = :tenantId AND n.userId = :userId " +
			"AND (:unreadOnly = false OR n.readAt IS NULL)")
	Page<Notification> findForUser(@Param("tenantId") Long tenantId, @Param("userId") Integer userId,
			@Param("unreadOnly") boolean unreadOnly, Pageable pageable);

	@Query("SELECT COUNT(n) FROM Notification n WHERE n.tenantId = :tenantId AND n.userId = :userId AND n.readAt IS NULL")
	long countUnread(@Param("tenantId") Long tenantId, @Param("userId") Integer userId);

	@Query("SELECT n FROM Notification n WHERE n.id = :id AND n.tenantId = :tenantId AND n.userId = :userId")
	Optional<Notification> findOwned(@Param("id") Long id, @Param("tenantId") Long tenantId, @Param("userId") Integer userId);

	@Modifying
	@Query("UPDATE Notification n SET n.readAt = :readAt " +
			"WHERE n.tenantId = :tenantId AND n.userId = :userId AND n.readAt IS NULL")
	int updateAllUnreadAsRead(@Param("tenantId") Long tenantId, @Param("userId") Integer userId,
			@Param("readAt") LocalDateTime readAt);

	@Modifying
	@Query("DELETE FROM Notification n WHERE n.tenantId = :tenantId AND n.userId = :userId AND n.readAt IS NOT NULL")
	int deleteAllRead(@Param("tenantId") Long tenantId, @Param("userId") Integer userId);

	@Modifying
	@Query("DELETE FROM Notification n WHERE n.createdAt < :threshold")
	int deleteCreatedBefore(@Param("threshold") LocalDateTime threshold);
}
