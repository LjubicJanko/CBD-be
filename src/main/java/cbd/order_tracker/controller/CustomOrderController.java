package cbd.order_tracker.controller;

import cbd.order_tracker.model.dto.request.CustomOrderEditReqDto;
import cbd.order_tracker.model.dto.request.CustomOrderReqDto;
import cbd.order_tracker.model.dto.response.CustomOrderCreatedDto;
import cbd.order_tracker.model.dto.response.OrderTrackingDTO;
import cbd.order_tracker.service.CustomOrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/public/custom-orders/{tenantSlug}")
@RequiredArgsConstructor
public class CustomOrderController {

	private final CustomOrderService customOrderService;

	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public CustomOrderCreatedDto create(@PathVariable String tenantSlug,
			@Valid @RequestPart("order") CustomOrderReqDto order,
			@RequestPart(value = "logo", required = false) MultipartFile logo,
			@RequestPart(value = "reference", required = false) MultipartFile reference) {
		return customOrderService.create(tenantSlug, order, logo, reference);
	}

	@PutMapping("/{trackingId}")
	public OrderTrackingDTO edit(@PathVariable String tenantSlug, @PathVariable String trackingId,
			@Valid @RequestBody CustomOrderEditReqDto edit) {
		return customOrderService.edit(tenantSlug, trackingId, edit);
	}
}
