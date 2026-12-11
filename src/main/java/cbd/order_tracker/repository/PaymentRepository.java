package cbd.order_tracker.repository;

import cbd.order_tracker.model.Payment;
import cbd.order_tracker.model.PaymentMethod;
import cbd.order_tracker.model.dto.response.PaymentReportRowDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, Long> {

	// Shared by every report query. The order join is explicit and o.deleted = false is explicit because
	// @SQLRestriction on OrderRecord is not relied on for the Payment -> order path.
	String REPORT_BASE_FROM = "FROM Payment p JOIN p.order o ";
	// The execution-status scope is not part of the base: see ACTIVE_ORDERS_FILTER and INCLUDE_ARCHIVED_FILTER.
	String REPORT_BASE_WHERE = "WHERE o.deleted = false AND o.tenant.id = :tenantId " +
			"AND (:from IS NULL OR p.paymentDate >= :from) " +
			"AND (:to IS NULL OR p.paymentDate <= :to)";
	String ACTIVE_ORDER_STATUSES = "o.executionStatus IN (cbd.order_tracker.model.OrderExecutionStatus.ACTIVE, " +
			"cbd.order_tracker.model.OrderExecutionStatus.PAUSED)";
	/** Payments of active and paused orders only. */
	String ACTIVE_ORDERS_FILTER = " AND " + ACTIVE_ORDER_STATUSES;
	/** Active and paused orders, plus archived ones when :includeArchived is true. Canceled orders never count. */
	String INCLUDE_ARCHIVED_FILTER = " AND (" + ACTIVE_ORDER_STATUSES + " OR (:includeArchived = true " +
			"AND o.executionStatus = cbd.order_tracker.model.OrderExecutionStatus.ARCHIVED))";
	String METHODS_FILTER = " AND (:methodFilter = false " +
			"OR (:hasMethods = true AND p.paymentMethod IN :methods) " +
			"OR (:includeUnspecified = true AND p.paymentMethod IS NULL))";

	void delete(Payment paymentToDelete);

	List<Payment> findByOrderId(Long orderId);

	/** Paged payment rows as a DTO projection (Payment entities are never loaded). Sort comes from the Pageable. */
	@Query(value = "SELECT new cbd.order_tracker.model.dto.response.PaymentReportRowDto(" +
			"p.id, o.id, o.name, o.trackingId, p.payer, p.amount, p.paymentDate, p.paymentMethod, p.note, " +
			"o.executionStatus) " +
			REPORT_BASE_FROM + REPORT_BASE_WHERE + INCLUDE_ARCHIVED_FILTER + METHODS_FILTER,
			countQuery = "SELECT COUNT(p) " + REPORT_BASE_FROM + REPORT_BASE_WHERE + INCLUDE_ARCHIVED_FILTER +
					METHODS_FILTER)
	Page<PaymentReportRowDto> findPaymentReportRows(
			@Param("tenantId") Long tenantId,
			@Param("from") LocalDate from,
			@Param("to") LocalDate to,
			@Param("methodFilter") boolean methodFilter,
			@Param("hasMethods") boolean hasMethods,
			@Param("methods") List<PaymentMethod> methods,
			@Param("includeUnspecified") boolean includeUnspecified,
			@Param("includeArchived") boolean includeArchived,
			Pageable pageable);

	/** One row per payment method (null method = its own group): [PaymentMethod|null, BigDecimal sum, Long count]. Ignores the methods filter. */
	@Query("SELECT p.paymentMethod, SUM(p.amount), COUNT(p) " + REPORT_BASE_FROM + REPORT_BASE_WHERE +
			INCLUDE_ARCHIVED_FILTER + " GROUP BY p.paymentMethod")
	List<Object[]> sumPaymentsByMethod(
			@Param("tenantId") Long tenantId,
			@Param("from") LocalDate from,
			@Param("to") LocalDate to,
			@Param("includeArchived") boolean includeArchived);

	/** Sum of payments by payment date on active and paused orders (no method filter). Null when there are none. */
	@Query("SELECT SUM(p.amount) " + REPORT_BASE_FROM + REPORT_BASE_WHERE + ACTIVE_ORDERS_FILTER)
	BigDecimal sumPaymentAmounts(
			@Param("tenantId") Long tenantId,
			@Param("from") LocalDate from,
			@Param("to") LocalDate to);
}
