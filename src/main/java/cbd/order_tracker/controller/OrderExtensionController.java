package cbd.order_tracker.controller;

import jakarta.validation.Valid;
import cbd.order_tracker.model.ContactInfo;
import cbd.order_tracker.model.dto.request.OrderExtensionReqDto;
import cbd.order_tracker.model.dto.response.OrderExtensionDto;
import cbd.order_tracker.service.OrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

// Public endpoints. Tenant resolution, the order-extension feature check and the tenant
// context binding all happen in OrderService.
@RestController
@RequestMapping("/api/orderExtend/{tenantSlug}")
@RequiredArgsConstructor
public class OrderExtensionController {

    private final OrderService orderService;

    @PostMapping("/create")
    public OrderExtensionDto createOrderExtension(@PathVariable String tenantSlug, @Valid @RequestBody OrderExtensionReqDto order) {
        return orderService.createExtension(tenantSlug, order);
    }

    @PutMapping("/editContactInfo/{trackingId}")
    public OrderExtensionDto editContactInfo(@PathVariable String tenantSlug, @PathVariable String trackingId, @Valid @RequestBody ContactInfo contactInfo) {
        return orderService.editContactInfo(tenantSlug, trackingId, contactInfo);
    }

    @PutMapping("/edit/{trackingId}")
    public OrderExtensionDto editExtension(@PathVariable String tenantSlug, @PathVariable String trackingId, @Valid @RequestBody OrderExtensionReqDto dto) {
        return orderService.editExtension(tenantSlug, trackingId, dto);
    }
}
