package cbd.order_tracker.service;

import cbd.order_tracker.model.FileKind;
import cbd.order_tracker.model.dto.response.CustomOrderDto;
import cbd.order_tracker.model.dto.response.CustomOrderFileDto;

import java.util.Collection;
import java.util.Map;

public interface CustomOrderQueryService {

	Map<Long, CustomOrderDto> findByOrderIds(Collection<Long> orderIds);

	CustomOrderFileDto findFile(Long orderId, FileKind kind);
}
