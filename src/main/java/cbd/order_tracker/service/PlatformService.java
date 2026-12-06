package cbd.order_tracker.service;

import cbd.order_tracker.model.dto.request.RegisterUserDto;
import cbd.order_tracker.model.dto.response.UserDto;
import cbd.order_tracker.model.dto.request.CreateTenantReqDto;
import cbd.order_tracker.model.dto.request.UpdateOwnTenantReqDto;
import cbd.order_tracker.model.dto.response.TenantLogoDto;
import cbd.order_tracker.model.dto.response.TenantPublicDto;
import cbd.order_tracker.model.dto.response.TenantResDto;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

public interface PlatformService {

	List<TenantResDto> getAllTenants();

	TenantResDto getTenantById(Long id);

	TenantResDto createTenant(CreateTenantReqDto dto);

	TenantResDto updateTenant(Long id, CreateTenantReqDto dto);

	TenantResDto updateOwnTenant(Long tenantId, UpdateOwnTenantReqDto dto);

	void deactivateTenant(Long id);

	UserDto createUserForTenant(Long tenantId, RegisterUserDto dto);

	TenantResDto uploadLogo(Long tenantId, MultipartFile file);

	void deleteLogo(Long tenantId);

	TenantPublicDto getPublicTenant(String slug);

	/** The active tenant's logo; 404 when the tenant is unknown/inactive or has no logo. */
	TenantLogoDto getTenantLogo(String slug);
}
