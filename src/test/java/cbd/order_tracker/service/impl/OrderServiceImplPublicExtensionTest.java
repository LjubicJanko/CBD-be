package cbd.order_tracker.service.impl;

import cbd.order_tracker.config.FeatureGuard;
import cbd.order_tracker.config.TenantContext;
import cbd.order_tracker.exceptions.TenantNotFoundException;
import cbd.order_tracker.model.ContactInfo;
import cbd.order_tracker.model.OrderRecord;
import cbd.order_tracker.model.Tenant;
import cbd.order_tracker.model.dto.request.OrderExtensionReqDto;
import cbd.order_tracker.model.enums.Feature;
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

import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The public order-extension and tracking paths: tenant resolution by slug, the feature gate
 * and the tenant-context binding moved here from the controllers.
 */
class OrderServiceImplPublicExtensionTest {

	private static final long TENANT_ID = 7L;

	private OrderRepository orderRepository;
	private TenantRepository tenantRepository;
	private OrderServiceImpl service;
	private Tenant tenant;

	@BeforeEach
	void setup() {
		orderRepository = mock(OrderRepository.class);
		tenantRepository = mock(TenantRepository.class);
		service = new OrderServiceImpl(mock(UserUtil.class), orderRepository, mock(PaymentRepository.class),
				mock(OrderStatusHistoryRepository.class), tenantRepository, new FeatureGuard(), mock(NotificationService.class));
		tenant = new Tenant("Acme", "acme");
		tenant.setId(TENANT_ID);
		tenant.setFeatures(Set.of(Feature.ORDER_EXTENSION.getKey()));
		when(tenantRepository.findBySlug("acme")).thenReturn(Optional.of(tenant));
		when(tenantRepository.findBySlug("missing")).thenReturn(Optional.empty());
	}

	@AfterEach
	void cleanup() {
		TenantContext.clear();
	}

	private static OrderExtensionReqDto validRequest() {
		ContactInfo ci = new ContactInfo();
		ci.setFullName("Ana Anic");
		ci.setPhoneNumber("+381 60 123456");
		ci.setZipCode("11000");
		ci.setCity("Beograd");
		ci.setAddress("Ulica 1");
		OrderExtensionReqDto dto = new OrderExtensionReqDto();
		dto.setName("Dres");
		dto.setDescription("10 komada");
		dto.setContactInfo(ci);
		return dto;
	}

	@Test
	void createExtensionAssignsTheSlugTenantAndClearsTheContextAfterwards() {
		AtomicReference<Long> contextDuringSave = new AtomicReference<>();
		when(orderRepository.save(any(OrderRecord.class))).thenAnswer(i -> {
			contextDuringSave.set(TenantContext.getTenantId());
			return i.getArgument(0);
		});

		service.createExtension("ACME", validRequest());

		ArgumentCaptor<OrderRecord> captor = ArgumentCaptor.forClass(OrderRecord.class);
		verify(orderRepository).save(captor.capture());
		assertThat(captor.getValue().getTenant()).isSameAs(tenant);
		assertThat(contextDuringSave.get()).isEqualTo(TENANT_ID);
		assertThat(TenantContext.getTenantId()).isNull();
	}

	@Test
	void unknownOrInactiveTenantIs404() {
		assertThatThrownBy(() -> service.createExtension("missing", validRequest()))
				.isInstanceOf(TenantNotFoundException.class);

		tenant.setActive(false);
		assertThatThrownBy(() -> service.editExtension("acme", "abc", validRequest()))
				.isInstanceOf(TenantNotFoundException.class);
		verify(orderRepository, never()).save(any());
	}

	@Test
	void tenantWithoutTheFeatureIsDeniedAndTheContextIsStillCleared() {
		tenant.setFeatures(Set.of());

		assertThatThrownBy(() -> service.editContactInfo("acme", "abc", new ContactInfo()))
				.isInstanceOf(AccessDeniedException.class);
		assertThat(TenantContext.getTenantId()).isNull();
		verify(orderRepository, never()).save(any());
	}

	@Test
	void trackingRequiresTheOrderExtensionFeature() {
		tenant.setFeatures(Set.of());

		assertThatThrownBy(() -> service.getOrderByTrackingId("acme", "abc"))
				.isInstanceOf(AccessDeniedException.class);
		verify(orderRepository, never()).findByTrackingId(anyString(), anyLong());
	}

	@Test
	void trackingAnUnknownTenantIs404() {
		assertThatThrownBy(() -> service.getOrderByTrackingId("missing", "abc"))
				.isInstanceOf(TenantNotFoundException.class);
	}
}
