package cbd.order_tracker.service.impl;

import cbd.order_tracker.exceptions.ResourceNotFound;
import cbd.order_tracker.exceptions.TenantNotFoundException;
import cbd.order_tracker.model.Tenant;
import cbd.order_tracker.model.dto.request.CreateTenantReqDto;
import cbd.order_tracker.model.dto.response.TenantLogoDto;
import cbd.order_tracker.repository.RolesRepository;
import cbd.order_tracker.repository.TenantRepository;
import cbd.order_tracker.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Logo lookup moved out of PublicController. */
class PlatformServiceImplTenantLogoTest {

	private TenantRepository tenantRepository;
	private PlatformServiceImpl service;
	private Tenant tenant;

	@BeforeEach
	void setup() {
		tenantRepository = mock(TenantRepository.class);
		service = new PlatformServiceImpl(tenantRepository, mock(UserRepository.class),
				mock(RolesRepository.class), mock(PasswordEncoder.class));
		tenant = new Tenant("Acme", "acme");
		when(tenantRepository.findBySlug("acme")).thenReturn(Optional.of(tenant));
	}

	@Test
	void createTenantIgnoresClientSentFeatures() {
		when(tenantRepository.save(any(Tenant.class))).thenAnswer(invocation -> invocation.getArgument(0));
		CreateTenantReqDto dto = new CreateTenantReqDto();
		dto.setName("Fresh");
		dto.setSlug("fresh");
		dto.setFeatures(List.of("custom-order", "reports"));

		assertThat(service.createTenant(dto).getFeatures())
				.containsExactlyInAnyOrder("orders", "order-extension", "banners");
	}

	@Test
	void returnsTheStoredBytesAndContentType() {
		tenant.setLogoBytes(new byte[]{1, 2, 3});
		tenant.setLogoContentType("image/png");

		TenantLogoDto logo = service.getTenantLogo("ACME");

		assertThat(logo.bytes()).containsExactly(1, 2, 3);
		assertThat(logo.contentType()).isEqualTo("image/png");
	}

	@Test
	void defaultsTheContentTypeToPng() {
		tenant.setLogoBytes(new byte[]{1});

		assertThat(service.getTenantLogo("acme").contentType()).isEqualTo("image/png");
	}

	@Test
	void missingLogoIs404() {
		assertThatThrownBy(() -> service.getTenantLogo("acme")).isInstanceOf(ResourceNotFound.class);
		tenant.setLogoBytes(new byte[0]);
		assertThatThrownBy(() -> service.getTenantLogo("acme")).isInstanceOf(ResourceNotFound.class);
	}

	@Test
	void unknownOrInactiveTenantIs404() {
		when(tenantRepository.findBySlug("missing")).thenReturn(Optional.empty());
		assertThatThrownBy(() -> service.getTenantLogo("missing")).isInstanceOf(TenantNotFoundException.class);

		tenant.setActive(false);
		tenant.setLogoBytes(new byte[]{1});
		assertThatThrownBy(() -> service.getTenantLogo("acme")).isInstanceOf(TenantNotFoundException.class);
	}
}
