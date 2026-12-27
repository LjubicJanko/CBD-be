package cbd.order_tracker.service.impl;

import cbd.order_tracker.config.FeatureGuard;
import cbd.order_tracker.config.TenantContext;
import cbd.order_tracker.config.TenantGuard;
import cbd.order_tracker.exceptions.OrderAlreadyMovedException;
import cbd.order_tracker.exceptions.OrderNotEditableException;
import cbd.order_tracker.exceptions.OrderNotFoundException;
import cbd.order_tracker.exceptions.PaymentNotFoundException;
import cbd.order_tracker.exceptions.TenantNotFoundException;
import cbd.order_tracker.model.*;
import cbd.order_tracker.model.dto.request.*;
import cbd.order_tracker.model.dto.response.*;
import cbd.order_tracker.model.dto.request.CombineExtensionsReqDto;
import cbd.order_tracker.model.dto.request.EditPrintFilesUrlDto;
import cbd.order_tracker.model.dto.request.EditShipmentInfoDto;
import cbd.order_tracker.model.dto.request.OrderExtensionReqDto;
import cbd.order_tracker.model.dto.request.OrderRequestDto;
import cbd.order_tracker.model.enums.Feature;
import cbd.order_tracker.model.dto.response.OrderExtensionDto;
import cbd.order_tracker.repository.*;
import cbd.order_tracker.service.CustomOrderQueryService;
import cbd.order_tracker.service.NotificationService;
import cbd.order_tracker.service.OrderService;
import cbd.order_tracker.util.ContactInfoValidator;
import cbd.order_tracker.util.OrderExtensionMapper;
import cbd.order_tracker.util.OrderMapper;
import cbd.order_tracker.util.PaymentMapper;
import cbd.order_tracker.util.PrintFilesUrlValidator;
import cbd.order_tracker.util.UserUtil;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.JpaSort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

@Service
@RequiredArgsConstructor
public class OrderServiceImpl implements OrderService {

	private static final Logger log = LoggerFactory.getLogger(OrderServiceImpl.class);
	private static final int MAX_PER_PAGE = 100;
	private static final String UNDATED_LAST_RANK = "(case when o.plannedEndingDate is null then 1 else 0 end)";
	private static final String PAUSED_LAST_RANK =
			"(case when o.executionStatus = cbd.order_tracker.model.OrderExecutionStatus.PAUSED then 1 else 0 end)";

	private final UserUtil userUtil;
	private final OrderRepository orderRepository;
	private final PaymentRepository paymentRepository;
	private final OrderStatusHistoryRepository statusHistoryRepository;
	private final TenantRepository tenantRepository;
	private final FeatureGuard featureGuard;
	private final NotificationService notificationService;
	private final CustomOrderQueryService customOrderQueryService;

	private OrderRecord findOrderForCurrentTenant(Long id) {
		OrderRecord order = orderRepository.findById(id)
				.orElseThrow(() -> new OrderNotFoundException("Order not found with id: " + id));
		TenantGuard.assertTenantMatch(order.getTenant());
		return order;
	}

	private OrderRecord lockOrderForCurrentTenant(Long id) {
		OrderRecord order = orderRepository.findByIdForUpdate(id)
				.orElseThrow(() -> new OrderNotFoundException("Order not found with id: " + id));
		TenantGuard.assertTenantMatch(order.getTenant());
		return order;
	}

	private static boolean requiresAdminForExecutionChange(OrderExecutionStatus current, OrderExecutionStatus requested) {
		return current == OrderExecutionStatus.ARCHIVED
				|| current == OrderExecutionStatus.CANCELED
				|| requested == OrderExecutionStatus.ARCHIVED;
	}

	private static boolean hasPrivilege(Collection<Role> roles, String privilege) {
		return roles.stream()
				.filter(role -> role.getPrivileges() != null)
				.flatMap(role -> role.getPrivileges().stream())
				.anyMatch(p -> privilege.equals(p.getName()));
	}

	private static boolean isAllowed(Collection<Role> roles, String privilege) {
		return OrderMapper.isAdmin(roles) || hasPrivilege(roles, privilege);
	}

	private static void requirePrivilege(Collection<Role> roles, String privilege) {
		if (!isAllowed(roles, privilege)) {
			throw new AccessDeniedException("The " + privilege + " privilege is required");
		}
	}

	private void requirePrivilege(String privilege) {
		requirePrivilege(userUtil.getCurrentUserRoles(), privilege);
	}

	private static Long latestHistoryId(List<OrderStatusHistory> history, Predicate<OrderStatusHistory> filter) {
		return history.stream()
				.filter(filter)
				.map(OrderStatusHistory::getId)
				.filter(Objects::nonNull)
				.max(Long::compare)
				.orElse(null);
	}

	private Long tenantId() {
		return TenantContext.requireTenantId();
	}

	private Tenant findActiveTenantBySlug(String tenantSlug) {
		return tenantRepository.findBySlug(tenantSlug.toLowerCase())
				.filter(Tenant::isActive)
				.orElseThrow(() -> new TenantNotFoundException("Tenant not found"));
	}

	private <T> T inPublicExtensionTenant(String tenantSlug, Function<Tenant, T> action) {
		Tenant tenant = findActiveTenantBySlug(tenantSlug);
		TenantContext.setTenantId(tenant.getId());
		try {
			featureGuard.requireFeature(tenant, Feature.ORDER_EXTENSION.getKey());
			return action.apply(tenant);
		} finally {
			TenantContext.clear();
		}
	}

	private static void validatePayment(BigDecimal amount, LocalDate paymentDate) {
		if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
			throw new IllegalArgumentException("Payment amount must be greater than zero");
		}
		if (paymentDate == null) {
			throw new IllegalArgumentException("Payment date is required");
		}
	}

	private OrderDTO toStaffDto(OrderRecord orderRecord, List<OrderStatusHistory> history, Collection<Role> roles) {
		return toStaffDto(orderRecord, history, roles, null);
	}

	private OrderDTO toStaffDto(OrderRecord orderRecord, List<OrderStatusHistory> history, Collection<Role> roles,
			List<Payment> payments) {
		OrderDTO dto = OrderMapper.toDto(orderRecord, history, roles, payments);
		if (orderRecord.isCustomerOrder()) {
			dto.setCustomOrder(customOrderOf(orderRecord));
		}
		return dto;
	}

	private CustomOrderDto customOrderOf(OrderRecord orderRecord) {
		return customOrderQueryService.findByOrderIds(List.of(orderRecord.getId())).get(orderRecord.getId());
	}

	@Transactional
	@Override
	public OrderDTO createOrder(OrderRequestDto order) {
		Set<Role> roles = userUtil.getCurrentUserRoles();
		requirePrivilege(roles, "order-create");
		OrderRecord newOrder = new OrderRecord(order);
		Tenant tenant = tenantRepository.findById(tenantId())
				.orElseThrow(() -> new TenantNotFoundException("Tenant not found"));
		newOrder.setTenant(tenant);
		if (!OrderMapper.isAdmin(roles)) {
			newOrder.setInternalNote(false);
		}
		OrderRecord orderRecord = orderRepository.save(newOrder);

		return toStaffDto(orderRecord, new ArrayList<>(), roles);
	}

	@Transactional
	@Override
	public OrderExtensionDto createExtension(String tenantSlug, OrderExtensionReqDto orderExtensionReqDto) {
		return inPublicExtensionTenant(tenantSlug, tenant -> {
			OrderRecord newOrder = new OrderRecord(orderExtensionReqDto);
			newOrder.setTenant(tenant);
			OrderRecord orderRecord = orderRepository.save(newOrder);
			Long historyId = latestHistoryId(orderRecord.getStatusHistory(), h -> h.getStatus() == OrderStatus.PENDING);
			notificationService.notifyExtensionRequested(orderRecord, historyId);
			return OrderExtensionMapper.toDto(orderRecord);
		});
	}

	@Transactional
	@Override
	public OrderDTO updateOrder(Long id, OrderRequestDto order) {
		OrderRecord orderRecord = findOrderForCurrentTenant(id);
		Set<Role> roles = userUtil.getCurrentUserRoles();
		requirePrivilege(roles, "order-info-edit");
		boolean isAdmin = OrderMapper.isAdmin(roles);
		if (isAdmin && order.getSalePrice() == null) {
			throw new IllegalArgumentException("salePrice is required");
		}
		orderRecord.setName(order.getName());
		orderRecord.setDescription(order.getDescription());
		if (isAdmin) {
			orderRecord.setNote(order.getNote());
			if (order.getInternalNote() != null) {
				orderRecord.setInternalNote(order.getInternalNote());
			}
			applySalePrice(orderRecord, order.getSalePrice());
		} else if (!Boolean.TRUE.equals(orderRecord.getInternalNote())) {
			orderRecord.setNote(order.getNote());
		}
		orderRecord.setAcquisitionCost(order.getAcquisitionCost());
		BigDecimal cost = orderRecord.getAcquisitionCost() != null ? orderRecord.getAcquisitionCost() : BigDecimal.ZERO;
		orderRecord.setPriceDifference(orderRecord.getSalePrice().subtract(cost));
		orderRecord.setPriority(order.getPriority());
		orderRecord.setPlannedEndingDate(order.getPlannedEndingDate());
		orderRecord.setLegalEntity(order.isLegalEntity());

		var history = getOrderStatusHistory(id);

		return toStaffDto(orderRepository.save(orderRecord), history, roles);
	}

	private static void applySalePrice(OrderRecord orderRecord, BigDecimal salePrice) {
		BigDecimal paid = orderRecord.getAmountPaid() != null ? orderRecord.getAmountPaid() : BigDecimal.ZERO;
		orderRecord.setSalePrice(salePrice);
		orderRecord.setSalePriceWithTax(salePrice.multiply(BigDecimal.valueOf(1.2)));
		orderRecord.setAmountLeftToPay(orderRecord.getSalePrice().subtract(paid));
		orderRecord.setAmountLeftToPayWithTax(orderRecord.getSalePriceWithTax().subtract(paid));
	}

	@Transactional
	@Override
	public OrderDTO changeExecutionStatus(Long id, OrderExecutionStatus executionStatus, String note, LocalDate plannedEndingDate) {
		OrderRecord orderRecord = findOrderForCurrentTenant(id);
		Set<Role> roles = userUtil.getCurrentUserRoles();
		if (requiresAdminForExecutionChange(orderRecord.getExecutionStatus(), executionStatus)
				&& !OrderMapper.isAdmin(roles)) {
			throw new AccessDeniedException("Only a company admin can change the status of an archived or canceled order");
		}
		if (executionStatus == OrderExecutionStatus.CANCELED && !OrderMapper.isAdmin(roles)
				&& !hasPrivilege(roles, "order-cancel")) {
			throw new AccessDeniedException("The order-cancel privilege is required to cancel an order");
		}
		if (executionStatus == OrderExecutionStatus.ACTIVE || executionStatus == OrderExecutionStatus.PAUSED) {
			requirePrivilege(roles, "order-pause");
		}
		boolean reactivating = executionStatus == OrderExecutionStatus.ACTIVE
				&& orderRecord.getExecutionStatus() != OrderExecutionStatus.ACTIVE
				&& (orderRecord.getExecutionStatus() == OrderExecutionStatus.PAUSED
						|| orderRecord.getPlannedEndingDate() == null);
		if (reactivating) {
			if (plannedEndingDate == null) {
				throw new IllegalArgumentException("plannedEndingDate is required to reactivate an order without an expected completion date");
			}
			if (plannedEndingDate.isBefore(DeadlineStatus.today())) {
				throw new IllegalArgumentException("plannedEndingDate must not be in the past");
			}
			orderRecord.setPlannedEndingDate(plannedEndingDate);
		} else if (executionStatus == OrderExecutionStatus.PAUSED) {
			orderRecord.setPlannedEndingDate(null);
		}
		OrderExecutionStatus previousExecutionStatus = orderRecord.getExecutionStatus();
		orderRecord.setExecutionStatus(executionStatus);
		orderRecord.setPausingComment(note);
		orderRecord.addExecutionStatusHistory(executionStatus, note);
		orderRepository.save(orderRecord);

		List<OrderStatusHistory> history = statusHistoryRepository.findByOrderId(id);
		if (previousExecutionStatus != executionStatus) {
			Long historyId = latestHistoryId(history, h -> h.getExecutionStatus() == executionStatus);
			notificationService.notifyExecutionStatusChanged(orderRecord, previousExecutionStatus, executionStatus, historyId);
		}

		return toStaffDto(orderRecord, history, roles);
	}

	@Transactional
	@Override
	public OrderDTO pauseOrder(Long id, String pausingComment) {
		return changeExecutionStatus(id, OrderExecutionStatus.PAUSED, pausingComment, null);
	}

	@Transactional
	@Override
	public OrderDTO reactivateOrder(Long id, LocalDate plannedEndingDate) {
		return changeExecutionStatus(id, OrderExecutionStatus.ACTIVE, null, plannedEndingDate);
	}

	@Transactional
	@Override
	public OrderDTO changeStatus(Long id, String closingComment, String postalCode, String postalService, String printFilesUrl,
			OrderStatus expectedStatus) {
		OrderRecord orderRecord = lockOrderForCurrentTenant(id);
		if (expectedStatus != orderRecord.getStatus()) {
			throw new OrderAlreadyMovedException(orderRecord.getStatus());
		}
		if (orderRecord.awaitsApproval()) {
			if (!OrderMapper.isAdmin(userUtil.getCurrentUserRoles())) {
				throw new AccessDeniedException("Only a company admin can approve a customer order");
			}
		} else {
			String movePrivilege = NotificationRecipientRules.moveOutPrivilege(orderRecord.getStatus());
			if (movePrivilege != null) {
				requirePrivilege(movePrivilege);
			}
		}
		String link = PrintFilesUrlValidator.normalize(printFilesUrl);
		if (link != null) {
			PrintFilesUrlValidator.validate(link);
			if (orderRecord.nextStage() != OrderStatus.PRINT_READY) {
				throw new IllegalArgumentException("printFilesUrl can only be set when moving the order to PRINT_READY");
			}
		}
		String currentUser = UserUtil.getCurrentUserName();
		List<OrderStatusHistory> historyList = getOrderStatusHistory(id);
		var lastHistoryRecord = historyList.get(historyList.size() - 1);
		lastHistoryRecord.setClosingComment(closingComment);
		lastHistoryRecord.setUser(currentUser);
		orderRecord.setStatusHistory(historyList);
		OrderStatus fromStatus = orderRecord.getStatus();
		orderRecord.nextStatus(postalCode, postalService, link);
		orderRepository.save(orderRecord);

		List<OrderStatusHistory> history = statusHistoryRepository.findByOrderId(id);
		OrderStatus toStatus = orderRecord.getStatus();
		Long historyId = latestHistoryId(history, h -> h.getStatus() == toStatus && h.getExecutionStatus() == null);
		notificationService.notifyStatusChanged(orderRecord, fromStatus, toStatus, historyId);
		Set<Role> roles = userUtil.getCurrentUserRoles();

		return toStaffDto(orderRecord, history, roles);
	}

	@Transactional
	@Override
	public UpdatePaymentsResponse addPayment(Long id, PaymentRequestDto payment) {
		OrderRecord orderRecord = findOrderForCurrentTenant(id);
		requirePrivilege("payment-add");
		validatePayment(payment.getAmount(), payment.getPaymentDate());
		orderRecord.addPayment(payment);
		orderRecord = orderRepository.save(orderRecord);

		return toPaymentsResponse(orderRecord);
	}

	@Transactional
	@Override
	public UpdatePaymentsResponse editPayment(Long orderId, EditPaymentRequestDto updatedPayment) {
		OrderRecord orderRecord = findOrderForCurrentTenant(orderId);
		requirePrivilege("payment-add");
		validatePayment(updatedPayment.getAmount(), updatedPayment.getPaymentDate());
		Payment existingPayment = orderRecord.getPayments().stream()
				.filter(payment -> payment.getId().equals(updatedPayment.getId()))
				.findFirst()
				.orElseThrow(() -> new PaymentNotFoundException("Payment not found"));

		var diff = existingPayment.getAmount().subtract(updatedPayment.getAmount());
		if (diff.compareTo(BigDecimal.ZERO) != 0) {
			var newAmountPaid = orderRecord.getAmountPaid().subtract(diff);
			orderRecord.setAmountPaid(newAmountPaid);
			orderRecord.setAmountLeftToPay(orderRecord.getSalePrice().subtract(newAmountPaid));
			orderRecord.setAmountLeftToPayWithTax(orderRecord.getSalePriceWithTax().subtract(newAmountPaid));
		}
		existingPayment.setPayer(updatedPayment.getPayer());
		existingPayment.setAmount(updatedPayment.getAmount());
		existingPayment.setPaymentDate(updatedPayment.getPaymentDate());
		existingPayment.setPaymentMethod(updatedPayment.getPaymentMethod());
		existingPayment.setNote(updatedPayment.getNote());
		orderRecord = orderRepository.save(orderRecord);

		return toPaymentsResponse(orderRecord);
	}

	@Transactional
	@Override
	public UpdatePaymentsResponse deletePayment(Long orderId, Long paymentId) {
		OrderRecord orderRecord = findOrderForCurrentTenant(orderId);
		requirePrivilege("payment-add");
		Payment paymentToDelete = orderRecord.getPayments().stream()
				.filter(payment -> payment.getId().equals(paymentId))
				.findFirst()
				.orElseThrow(() -> new PaymentNotFoundException("Payment not found"));

		orderRecord.getPayments().remove(paymentToDelete);
		orderRecord.setAmountPaid(orderRecord.getAmountPaid().subtract(paymentToDelete.getAmount()));
		orderRecord.setAmountLeftToPay(orderRecord.getSalePrice().subtract(orderRecord.getAmountPaid()));
		orderRecord.setAmountLeftToPayWithTax(orderRecord.getSalePriceWithTax().subtract(orderRecord.getAmountPaid()));
		orderRecord = orderRepository.save(orderRecord);
		paymentRepository.delete(paymentToDelete);

		return toPaymentsResponse(orderRecord);
	}

	private UpdatePaymentsResponse toPaymentsResponse(OrderRecord orderRecord) {
		List<PaymentDto> payments = orderRecord.getPayments().stream().map(PaymentMapper::toDto).toList();
		BigDecimal amountLeftToPay = null;
		if (OrderMapper.isAdmin(userUtil.getCurrentUserRoles())) {
			BigDecimal priceForCalculation = orderRecord.isLegalEntity() ? orderRecord.getSalePriceWithTax() : orderRecord.getSalePrice();
			amountLeftToPay = priceForCalculation.subtract(orderRecord.getAmountPaid());
		}
		return new UpdatePaymentsResponse(payments, orderRecord.getAmountPaid(), amountLeftToPay);
	}

	@Transactional(readOnly = true)
	@Override
	public OrderDTO getOrderById(Long id) {
		OrderRecord orderRecord = findOrderForCurrentTenant(id);
		Set<Role> roles = userUtil.getCurrentUserRoles();
		List<OrderStatusHistory> history = statusHistoryRepository.findByOrderId(id);
		List<Payment> payments = isAllowed(roles, "payment-add") ? paymentRepository.findByOrderId(id) : null;

		return toStaffDto(orderRecord, history, roles, payments);
	}

	@Transactional(readOnly = true)
	@Override
	public PageableResponse<OrderOverviewDto> fetchPageable(
			String searchTerm,
			List<OrderStatus> statuses,
			List<OrderPriority> priorities,
			String sortCriteria,
			String sort,
			List<OrderExecutionStatus> executionStatuses,
			Integer page,
			Integer perPage,
			boolean deadlineOnly) {
		if (executionStatuses == null || executionStatuses.isEmpty()) {
			executionStatuses = List.of(OrderExecutionStatus.ACTIVE, OrderExecutionStatus.PAUSED);
		}
		if (perPage == null || perPage < 1 || perPage > MAX_PER_PAGE) {
			throw new IllegalArgumentException("perPage must be between 1 and " + MAX_PER_PAGE);
		}
		if (deadlineOnly) {
			return toPageableResponse(page, perPage, orderRepository.findDeadlineOverview(searchTerm, statuses, priorities,
					DeadlineStatus.lastAtRiskDate(DeadlineStatus.today()), TenantContext.requireTenantId(),
					PageRequest.of(page, perPage)));
		}
		var direction = "asc".equalsIgnoreCase(sort) ? Sort.Direction.ASC : Sort.Direction.DESC;
		Sort orderSort;
		if ("creation-date".equals(sortCriteria)) {
			orderSort = Sort.by(direction, "creationTime").and(Sort.by("id"));
		} else {
			// MySQL 8 has no NULLS LAST, and Spring Data drops it for this query, so the null rank is explicit.
			orderSort = JpaSort.unsafe(Sort.Direction.ASC, PAUSED_LAST_RANK, UNDATED_LAST_RANK)
					.and(Sort.by(direction, "plannedEndingDate"))
					.and(Sort.by("id"));
		}
		Pageable pageRequest = PageRequest.of(page, perPage, orderSort);
		Page<OrderOverviewDto> orderDtos = orderRepository.findOverviewBySearchAndFilters(
				searchTerm, statuses, priorities, executionStatuses, TenantContext.requireTenantId(), pageRequest);

		return toPageableResponse(page, perPage, orderDtos);
	}

	private PageableResponse<OrderOverviewDto> toPageableResponse(Integer page, Integer perPage,
			Page<OrderOverviewDto> orderDtos) {
		if (!OrderMapper.isAdmin(userUtil.getCurrentUserRoles())) {
			orderDtos.getContent().forEach(dto -> dto.setAmountLeftToPay(null));
		}
		return new PageableResponse<>(page, perPage, orderDtos.getTotalPages(),
				orderDtos.getTotalElements(), orderDtos.getContent());
	}

	@Transactional(readOnly = true)
	@Override
	public DeadlineCountsDto deadlineCounts() {
		LocalDate today = DeadlineStatus.today();
		return orderRepository.countDeadlines(today, DeadlineStatus.lastAtRiskDate(today), TenantContext.requireTenantId());
	}

	@Transactional(readOnly = true)
	@Override
	public List<OrderDTO> getAll(List<OrderStatus> statuses) {
		Long tid = TenantContext.requireTenantId();
		Iterable<OrderRecord> orderRecords = (statuses != null && !statuses.isEmpty()) ?
				orderRepository.findByStatusIn(statuses, tid) : orderRepository.findAllByTenant(tid);

		List<OrderRecord> orderRecordList = StreamSupport.stream(orderRecords.spliterator(), false).toList();
		if (orderRecordList.isEmpty()) {
			return List.of();
		}

		List<Long> ids = orderRecordList.stream().map(OrderRecord::getId).toList();
		Map<Long, List<OrderStatusHistory>> historyByOrder = statusHistoryRepository.findByOrderIdIn(ids)
				.stream()
				.collect(Collectors.groupingBy(h -> h.getOrder().getId()));

		Set<Role> roles = userUtil.getCurrentUserRoles();
		Map<Long, CustomOrderDto> customOrders = customOrderQueryService.findByOrderIds(orderRecordList.stream()
				.filter(OrderRecord::isCustomerOrder)
				.map(OrderRecord::getId)
				.toList());
		return orderRecordList.stream()
				.map(o -> {
					OrderDTO dto = OrderMapper.toDto(o, historyByOrder.getOrDefault(o.getId(), List.of()), roles);
					dto.setCustomOrder(customOrders.get(o.getId()));
					return dto;
				})
				.collect(Collectors.toList());
	}

	@Transactional(readOnly = true)
	@Override
	public OrderTrackingDTO getOrderByTrackingId(String tenantSlug, String trackingId) {
		Tenant tenant = findActiveTenantBySlug(tenantSlug);
		if (!featureGuard.hasFeature(tenant, Feature.CUSTOM_ORDER.getKey())) {
			featureGuard.requireFeature(tenant, Feature.ORDER_EXTENSION.getKey());
		}
		Long tid = tenant.getId();
		OrderRecord orderRecord = orderRepository.findByTrackingId(trackingId, tid)
				.or(() -> orderRepository.findByAliasId(trackingId, tid))
				.orElseThrow(() -> new OrderNotFoundException("Order not found"));
		List<OrderStatusHistory> history = getOrderStatusHistory(orderRecord.getId());
		orderRecord.setStatusHistory(history);
		OrderTrackingDTO dto = OrderMapper.toOrderTrackingDTO(orderRecord);
		if (orderRecord.isCustomerOrder()) {
			dto.setExecutionStatus(orderRecord.getExecutionStatus());
			dto.setCustomOrder(customOrderOf(orderRecord));
			dto.setEditable(orderRecord.editableAsCustomerOrder()
					&& featureGuard.hasFeature(tenant, Feature.CUSTOM_ORDER.getKey()));
		} else if (!featureGuard.hasFeature(tenant, Feature.ORDER_EXTENSION.getKey())) {
			dto.setEditable(false);
		}
		return dto;
	}

	@Transactional(readOnly = true)
	@Override
	public CustomOrderFileDto getCustomOrderFile(Long id, FileKind kind) {
		findOrderForCurrentTenant(id);
		return customOrderQueryService.findFile(id, kind);
	}

	@Transactional
	@Override
	public void deleteOrder(Long id) {
		OrderRecord order = findOrderForCurrentTenant(id);
		requirePrivilege("order-cancel");
		order.setDeleted(true);
		orderRepository.save(order);
	}

	private List<OrderStatusHistory> getOrderStatusHistory(Long orderId) {
		return statusHistoryRepository.findByOrderId(orderId);
	}

	@Transactional(readOnly = true)
	@Override
	public PageableResponse<OrderOverviewDto> searchOrders(String searchTerm, Integer page, Integer perPage) {
		Pageable pageRequest = PageRequest.of(page, perPage);
		Page<OrderRecord> orderRecords;

		Long tid = TenantContext.requireTenantId();
		if (searchTerm == null || searchTerm.isEmpty()) {
			orderRecords = orderRepository.findAllByTenant(tid, pageRequest);
		} else {
			orderRecords = orderRepository.findByNameContainingOrDescriptionContaining(searchTerm, searchTerm, tid, pageRequest);
		}

		return toPageableResponse(page, perPage, orderRecords.map(OrderMapper::toOverviewDto));
	}

	@Transactional(readOnly = true)
	@Override
	public List<PaymentDto> getPayments(Long orderId) {
		findOrderForCurrentTenant(orderId);
		requirePrivilege("payment-add");
		return paymentRepository.findByOrderId(orderId).stream().map(PaymentMapper::toDto).toList();
	}

	@Transactional(readOnly = true)
	@Override
	public List<OrderStatusHistoryDTO> getHistory(Long orderId) {
		findOrderForCurrentTenant(orderId);
		var history = statusHistoryRepository.findByOrderId(orderId);

		return OrderMapper.mapStatusHistory(history);
	}

	@Transactional
	@Override
	public OrderExtensionDto editExtension(String tenantSlug, String trackingId, OrderExtensionReqDto dto) {
		return inPublicExtensionTenant(tenantSlug, tenant -> applyExtensionEdit(trackingId, dto));
	}

	private OrderExtensionDto applyExtensionEdit(String trackingId, OrderExtensionReqDto dto) {
		validateExtensionRequest(dto);

		OrderRecord orderRecord = lockByPublicId(trackingId)
				.orElseThrow(() -> new OrderNotFoundException("Order with tracking ID '" + trackingId + "' not found"));
		requireEditableByCustomer(orderRecord);
		orderRecord.setName(dto.getName());
		orderRecord.setDescription(dto.getDescription());
		ContactInfo contactInfo = dto.getContactInfo();
		orderRecord.setContactInfo(contactInfo);
		orderRecord = orderRepository.save(orderRecord);
		return OrderExtensionMapper.toCustomerEditDto(orderRecord);
	}

	private Optional<OrderRecord> lockByPublicId(String trackingId) {
		Long tid = tenantId();
		return orderRepository.findIdByTrackingId(trackingId, tid)
				.or(() -> orderRepository.findIdByAliasId(trackingId, tid))
				.flatMap(orderRepository::findByIdForUpdate);
	}

	private static void requireEditableByCustomer(OrderRecord orderRecord) {
		if (!orderRecord.editableByCustomer()) {
			throw new OrderNotEditableException("This request can no longer be edited");
		}
	}

	private void validateExtensionRequest(OrderExtensionReqDto dto) {
		if (dto.getName() == null || dto.getName().isBlank()) {
			throw new IllegalArgumentException("Name is required");
		}
		if (dto.getDescription() == null || dto.getDescription().isBlank()) {
			throw new IllegalArgumentException("Description is required");
		}
		ContactInfoValidator.validate(dto.getContactInfo());
	}

	@Transactional
	@Override
	public OrderExtensionDto editContactInfo(String tenantSlug, String trackingId, ContactInfo contactInfo) {
		return inPublicExtensionTenant(tenantSlug, tenant -> applyContactInfoEdit(trackingId, contactInfo));
	}

	private OrderExtensionDto applyContactInfoEdit(String trackingId, ContactInfo contactInfo) {
		ContactInfoValidator.validate(contactInfo);

		OrderRecord orderRecord = lockByPublicId(trackingId)
				.orElseThrow(() -> new OrderNotFoundException("Order not found"));
		requireEditableByCustomer(orderRecord);
		orderRecord.setContactInfo(contactInfo);
		orderRecord = orderRepository.save(orderRecord);
		return OrderExtensionMapper.toCustomerEditDto(orderRecord);
	}

	@Transactional
	@Override
	public OrderDTO editOrderContactInfo(Long id, EditContactInfoReqDto dto) {
		Set<Role> roles = userUtil.getCurrentUserRoles();
		if (!OrderMapper.isAdmin(roles)) {
			throw new AccessDeniedException("Only a company admin can edit contact details");
		}
		Long tid = tenantId();
		OrderRecord orderRecord = orderRepository.findByIdForUpdate(id)
				.orElseThrow(() -> new OrderNotFoundException("Order not found with id: " + id));
		if (!tid.equals(orderRecord.getTenant().getId())) {
			throw new AccessDeniedException("Cross-tenant access denied");
		}
		ContactInfo contactInfo = dto.toContactInfo();
		ContactInfoValidator.validate(contactInfo);
		orderRecord.setContactInfo(contactInfo);
		orderRepository.save(orderRecord);

		return toStaffDto(orderRecord, getOrderStatusHistory(id), roles);
	}

	@Transactional
	@Override
	public OrderDTO editShipmentInfo(Long id, EditShipmentInfoDto dto) {
		OrderRecord orderRecord = findOrderForCurrentTenant(id);
		requirePrivilege("move-to-shipped");

		if (orderRecord.getStatus() != OrderStatus.SHIPPED) {
			throw new IllegalStateException("Order must be in SHIPPED status to edit shipment info");
		}

		java.util.Set<String> validServices = java.util.Set.of("d", "city", "aks", "post", "bex");
		if (dto.getPostalService() == null || !validServices.contains(dto.getPostalService())) {
			throw new IllegalArgumentException("postalService must be one of: d, city, aks, post, bex");
		}
		if (dto.getPostalCode() == null || dto.getPostalCode().isBlank()) {
			throw new IllegalArgumentException("postalCode must not be empty");
		}

		orderRecord.setPostalService(dto.getPostalService());
		orderRecord.setPostalCode(dto.getPostalCode());

		List<OrderStatusHistory> history = statusHistoryRepository.findByOrderId(id);
		history.stream()
				.filter(h -> h.getStatus() == OrderStatus.SHIPPED)
				.findFirst()
				.ifPresent(h -> {
					h.setPostalService(dto.getPostalService());
					h.setPostalCode(dto.getPostalCode());
				});

		orderRepository.save(orderRecord);

		Set<Role> roles = userUtil.getCurrentUserRoles();

		return toStaffDto(orderRecord, history, roles);
	}

	@Transactional
	@Override
	public OrderDTO editPrintFilesUrl(Long id, EditPrintFilesUrlDto dto) {
		OrderRecord orderRecord = findOrderForCurrentTenant(id);

		if (orderRecord.getStatus().compareTo(OrderStatus.PRINT_READY) < 0) {
			throw new IllegalArgumentException("Order must be at PRINT_READY or later to edit the print files link");
		}
		String link = PrintFilesUrlValidator.normalize(dto.getPrintFilesUrl());
		if (link != null) {
			PrintFilesUrlValidator.validate(link);
		}

		orderRecord.setPrintFilesUrl(link);

		List<OrderStatusHistory> history = statusHistoryRepository.findByOrderId(id);
		history.stream()
				.filter(h -> h.getStatus() == OrderStatus.PRINT_READY)
				.findFirst()
				.ifPresent(h -> h.setPrintFilesUrl(link));

		orderRepository.save(orderRecord);

		Set<Role> roles = userUtil.getCurrentUserRoles();

		return toStaffDto(orderRecord, history, roles);
	}

	private static void requireContactDetails(ContactInfo contactInfo) {
		if (contactInfo == null || Stream.of(contactInfo.getFullName(), contactInfo.getPhoneNumber(),
				contactInfo.getAddress(), contactInfo.getZipCode(), contactInfo.getCity())
				.anyMatch(value -> value == null || value.isBlank())) {
			throw new IllegalArgumentException("Full name, phone number, address, zip code and city are required");
		}
	}

	@Transactional
	@Override
	public OrderExtensionDto combineExtensions(CombineExtensionsReqDto dto) {
		if (!OrderMapper.isAdmin(userUtil.getCurrentUserRoles())) {
			throw new AccessDeniedException("Only a company admin can combine orders");
		}
		TenantContext.requireTenantId();
		requireContactDetails(dto.getContactInfo());
		List<Long> ids = dto.getExtensionIds();
		if (ids == null || ids.size() < 2) {
			throw new IllegalArgumentException("At least 2 extension IDs are required");
		}

		Long mainId = ids.get(0);
		OrderRecord mainOrder = findOrderForCurrentTenant(mainId);

		if (!Boolean.TRUE.equals(mainOrder.getExtension())) {
			throw new IllegalArgumentException("Order with id " + mainId + " is not an extension");
		}

		List<String> aliasIds = new ArrayList<>(mainOrder.getAliasIds());
		List<String> relatedOrderNames = new ArrayList<>();

		for (int i = 1; i < ids.size(); i++) {
			Long otherId = ids.get(i);
			OrderRecord otherOrder = findOrderForCurrentTenant(otherId);

			if (!Boolean.TRUE.equals(otherOrder.getExtension())) {
				throw new IllegalArgumentException("Order with id " + otherId + " is not an extension");
			}

			aliasIds.add(otherOrder.getTrackingId());
			aliasIds.addAll(otherOrder.getAliasIds());
			relatedOrderNames.add(otherOrder.getName());

			otherOrder.setDeleted(true);
			orderRepository.save(otherOrder);
		}

		mainOrder.setName(dto.getName());
		mainOrder.setDescription(dto.getDescription());
		mainOrder.setContactInfo(dto.getContactInfo());
		mainOrder.setAliasIds(aliasIds);
		mainOrder.addCombinedHistory(relatedOrderNames);

		orderRepository.save(mainOrder);
		Long historyId = latestHistoryId(statusHistoryRepository.findByOrderId(mainId),
				h -> h.getEventType() == OrderHistoryEventType.COMBINED);
		notificationService.notifyExtensionsCombined(mainOrder, historyId);
		return OrderExtensionMapper.toDto(mainOrder);
	}
}
