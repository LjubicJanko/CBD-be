package cbd.order_tracker.controller;

import cbd.order_tracker.model.dto.response.TenantLogoDto;
import cbd.order_tracker.model.dto.response.TenantPublicDto;
import cbd.order_tracker.service.PlatformService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/public")
@RequiredArgsConstructor
public class PublicController {

	private final PlatformService platformService;

	@GetMapping("/tenants/{slug}")
	public ResponseEntity<TenantPublicDto> getTenant(@PathVariable String slug) {
		return ResponseEntity.ok(platformService.getPublicTenant(slug));
	}

	@GetMapping("/tenants/{slug}/logo")
	public ResponseEntity<byte[]> getTenantLogo(@PathVariable String slug) {
		TenantLogoDto logo = platformService.getTenantLogo(slug);
		return ResponseEntity.ok()
				.header("Content-Type", logo.contentType())
				.header("Cache-Control", "public, max-age=60")
				.body(logo.bytes());
	}
}
