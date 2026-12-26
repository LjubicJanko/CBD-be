package cbd.order_tracker.service.impl;

import cbd.order_tracker.config.FeatureGuard;
import cbd.order_tracker.config.TenantContext;
import cbd.order_tracker.model.ContactInfo;
import cbd.order_tracker.model.OrderExecutionStatus;
import cbd.order_tracker.model.OrderHistoryEventType;
import cbd.order_tracker.model.OrderRecord;
import cbd.order_tracker.model.OrderStatus;
import cbd.order_tracker.model.OrderStatusHistory;
import cbd.order_tracker.model.Role;
import cbd.order_tracker.model.Tenant;
import cbd.order_tracker.model.dto.request.CombineExtensionsReqDto;
import cbd.order_tracker.model.dto.request.OrderExtensionReqDto;
import cbd.order_tracker.model.dto.request.OrderRequestDto;
import cbd.order_tracker.model.dto.request.PaymentRequestDto;
import cbd.order_tracker.model.enums.Feature;
import cbd.order_tracker.model.PaymentMethod;
import cbd.order_tracker.repository.OrderRepository;
import cbd.order_tracker.repository.OrderStatusHistoryRepository;
import cbd.order_tracker.repository.PaymentRepository;
import cbd.order_tracker.repository.TenantRepository;
import cbd.order_tracker.service.NotificationService;
import cbd.order_tracker.util.UserUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Order change notifications: the order service reports exactly the notifying changes (with the
 * from/to values and the id of the history row it just wrote), and nothing for a change that fails.
 */
class OrderServiceImplNotificationsTest {

	private static final Long TENANT_ID = 1L;
	private static final Long ORDER_ID = 100L;

	private OrderRepository orderRepository;
	private OrderStatusHistoryRepository historyRepository;
	private TenantRepository tenantRepository;
	private UserUtil userUtil;
	private NotificationService notificationService;
	private OrderServiceImpl service;
	private Tenant tenant;
	private final AtomicLong nextHistoryId = new AtomicLong(500);

	@BeforeEach
	void setup() {
		orderRepository = mock(OrderRepository.class);
		historyRepository = mock(OrderStatusHistoryRepository.class);
		tenantRepository = mock(TenantRepository.class);
		userUtil = mock(UserUtil.class);
		notificationService = mock(NotificationService.class);
		service = new OrderServiceImpl(userUtil, orderRepository, mock(PaymentRepository.class),
				historyRepository, tenantRepository, new FeatureGuard(), notificationService);
		tenant = new Tenant("Acme", "acme");
		tenant.setId(TENANT_ID);
		tenant.setFeatures(Set.of(Feature.ORDER_EXTENSION.getKey()));
		TenantContext.setSuperadmin(false);
		TenantContext.setTenantId(TENANT_ID);
		SecurityContextHolder.getContext().setAuthentication(
				new UsernamePasswordAuthenticationToken("admin1", "pw", List.of()));
		when(userUtil.getCurrentUserRoles()).thenReturn(Set.of(new Role("company_admin")));
		// saving assigns ids to new history rows, like the IDENTITY insert does
		when(orderRepository.save(any(OrderRecord.class))).thenAnswer(i -> {
			OrderRecord saved = i.getArgument(0);
			saved.getStatusHistory().stream().filter(h -> h.getId() == null)
					.forEach(h -> h.setId(nextHistoryId.incrementAndGet()));
			return saved;
		});
	}

	@AfterEach
	void cleanup() {
		TenantContext.clear();
		SecurityContextHolder.clearContext();
	}

	private OrderRecord stored(Long id, OrderStatus status, OrderExecutionStatus execution, boolean extension) {
		OrderRequestDto dto = new OrderRequestDto();
		dto.setName("Jersey");
		dto.setSalePrice(new BigDecimal("100"));
		dto.setAcquisitionCost(new BigDecimal("40"));
		OrderRecord r = new OrderRecord(dto);
		r.setId(id);
		r.setTenant(tenant);
		r.setStatus(status);
		r.setExecutionStatus(execution);
		r.setExtension(extension);
		r.setPlannedEndingDate(LocalDate.now().plusDays(10));
		List<OrderStatusHistory> history = new ArrayList<>();
		OrderStatusHistory first = new OrderStatusHistory(r, status, null, null);
		first.setId(10L + id);
		history.add(first);
		r.setStatusHistory(history);
		when(orderRepository.findById(id)).thenReturn(Optional.of(r));
		when(orderRepository.findByIdForUpdate(id)).thenReturn(Optional.of(r));
		when(historyRepository.findByOrderId(id)).thenAnswer(i -> r.getStatusHistory());
		return r;
	}

	@Test
	void movingStatusForwardReportsFromToAndTheNewHistoryRow() {
		OrderRecord order = stored(ORDER_ID, OrderStatus.DESIGN, OrderExecutionStatus.ACTIVE, false);

		service.changeStatus(ORDER_ID, null, null, null, null, OrderStatus.DESIGN);

		verify(notificationService).notifyStatusChanged(same(order), eq(OrderStatus.DESIGN), eq(OrderStatus.PRINT_READY),
				eq(nextHistoryId.get()));
	}

	@Test
	void pausingReportsTheExecutionChangeAndItsHistoryRow() {
		OrderRecord order = stored(ORDER_ID, OrderStatus.SEWING, OrderExecutionStatus.ACTIVE, false);

		service.pauseOrder(ORDER_ID, "waiting for fabric");

		verify(notificationService).notifyExecutionStatusChanged(same(order), eq(OrderExecutionStatus.ACTIVE),
				eq(OrderExecutionStatus.PAUSED), eq(nextHistoryId.get()));
	}

	@Test
	void pausingAgainReportsTheNewestPausedRow() {
		OrderRecord order = stored(ORDER_ID, OrderStatus.SEWING, OrderExecutionStatus.ACTIVE, false);

		service.pauseOrder(ORDER_ID, "waiting for fabric");
		service.reactivateOrder(ORDER_ID, LocalDate.now().plusDays(3));
		service.pauseOrder(ORDER_ID, "waiting again");

		Long newestPausedRow = order.getStatusHistory().stream()
				.filter(h -> h.getExecutionStatus() == OrderExecutionStatus.PAUSED)
				.map(OrderStatusHistory::getId)
				.max(Long::compare).orElseThrow();
		ArgumentCaptor<Long> historyIds = ArgumentCaptor.forClass(Long.class);
		verify(notificationService, times(2)).notifyExecutionStatusChanged(same(order), eq(OrderExecutionStatus.ACTIVE),
				eq(OrderExecutionStatus.PAUSED), historyIds.capture());
		assertThat(historyIds.getAllValues()).doesNotHaveDuplicates();
		assertThat(historyIds.getAllValues().get(1)).isEqualTo(newestPausedRow).isEqualTo(nextHistoryId.get());
	}

	@Test
	void resumingReportsPausedToActive() {
		OrderRecord order = stored(ORDER_ID, OrderStatus.SEWING, OrderExecutionStatus.PAUSED, false);

		service.reactivateOrder(ORDER_ID, LocalDate.now().plusDays(3));

		verify(notificationService).notifyExecutionStatusChanged(same(order), eq(OrderExecutionStatus.PAUSED),
				eq(OrderExecutionStatus.ACTIVE), eq(nextHistoryId.get()));
	}

	@Test
	void cancelingReportsActiveToCanceled() {
		OrderRecord order = stored(ORDER_ID, OrderStatus.DESIGN, OrderExecutionStatus.ACTIVE, false);

		service.changeExecutionStatus(ORDER_ID, OrderExecutionStatus.CANCELED, "no", null);

		verify(notificationService).notifyExecutionStatusChanged(same(order), eq(OrderExecutionStatus.ACTIVE),
				eq(OrderExecutionStatus.CANCELED), eq(nextHistoryId.get()));
	}

	@Test
	void anUnchangedExecutionStatusNotifiesNobody() {
		stored(ORDER_ID, OrderStatus.DESIGN, OrderExecutionStatus.ACTIVE, false);

		service.changeExecutionStatus(ORDER_ID, OrderExecutionStatus.ACTIVE, null, LocalDate.now().plusDays(2));

		verifyNoInteractions(notificationService);
	}

	@Test
	void customerExtensionRequestReportsTheNewOrderAndItsPendingRow() {
		when(tenantRepository.findBySlug("acme")).thenReturn(Optional.of(tenant));
		ContactInfo ci = new ContactInfo();
		ci.setFullName("Ana Anic");
		OrderExtensionReqDto dto = new OrderExtensionReqDto();
		dto.setName("Jersey ext");
		dto.setDescription("10");
		dto.setContactInfo(ci);

		service.createExtension("acme", dto);

		verify(notificationService).notifyExtensionRequested(
				argThat(o -> "Jersey ext".equals(o.getName()) && o.getTenant() == tenant),
				eq(nextHistoryId.get()));
	}

	@Test
	void combiningExtensionsReportsTheMainOrderAndTheCombinedRow() {
		OrderRecord main = stored(ORDER_ID, OrderStatus.PENDING, OrderExecutionStatus.ACTIVE, true);
		stored(101L, OrderStatus.PENDING, OrderExecutionStatus.ACTIVE, true);
		CombineExtensionsReqDto dto = new CombineExtensionsReqDto();
		dto.setExtensionIds(List.of(ORDER_ID, 101L));
		dto.setName("Combined");
		ContactInfo contact = new ContactInfo();
		contact.setFullName("Ana Anic");
		contact.setPhoneNumber("+381 64 5550000");
		contact.setAddress("Knez Mihailova 1");
		contact.setZipCode("11000");
		contact.setCity("Beograd");
		dto.setContactInfo(contact);

		service.combineExtensions(dto);

		Long combinedRowId = main.getStatusHistory().stream()
				.filter(h -> h.getEventType() == OrderHistoryEventType.COMBINED)
				.findFirst().orElseThrow().getId();
		verify(notificationService).notifyExtensionsCombined(same(main), eq(combinedRowId));
	}

	@Test
	void rolledBackChangeCreatesNoNotification() {
		stored(ORDER_ID, OrderStatus.DONE, OrderExecutionStatus.ACTIVE, false);
		stored(101L, OrderStatus.DESIGN, OrderExecutionStatus.CANCELED, false);
		when(userUtil.getCurrentUserRoles()).thenReturn(Set.of(new Role("manufacturer")));

		assertThatThrownBy(() -> service.changeStatus(ORDER_ID, null, null, null, null, OrderStatus.DONE))
				.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> service.changeExecutionStatus(101L, OrderExecutionStatus.ACTIVE, null, LocalDate.now()))
				.isInstanceOf(AccessDeniedException.class);

		verifyNoInteractions(notificationService);
	}

	@Test
	void paymentsDoNotNotify() {
		stored(ORDER_ID, OrderStatus.DESIGN, OrderExecutionStatus.ACTIVE, false);
		PaymentRequestDto payment = new PaymentRequestDto();
		payment.setAmount(new BigDecimal("10"));
		payment.setPaymentDate(LocalDate.now());
		payment.setPaymentMethod(PaymentMethod.CASH);
		payment.setPayer("x");

		service.addPayment(ORDER_ID, payment);

		verifyNoInteractions(notificationService);
	}
}
