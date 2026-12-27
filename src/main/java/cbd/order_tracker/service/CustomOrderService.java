package cbd.order_tracker.service;

import cbd.order_tracker.model.dto.request.CustomOrderEditReqDto;
import cbd.order_tracker.model.dto.request.CustomOrderReqDto;
import cbd.order_tracker.model.dto.response.CustomOrderCreatedDto;
import cbd.order_tracker.model.dto.response.OrderTrackingDTO;
import org.springframework.web.multipart.MultipartFile;

public interface CustomOrderService {

	CustomOrderCreatedDto create(String tenantSlug, CustomOrderReqDto order, MultipartFile logo, MultipartFile reference);

	OrderTrackingDTO edit(String tenantSlug, String trackingId, CustomOrderEditReqDto edit);
}
