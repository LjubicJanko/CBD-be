package cbd.order_tracker.model.dto.response;

import cbd.order_tracker.model.DesignVariant;
import cbd.order_tracker.model.KitRole;

import java.util.List;

public record CustomOrderDesignDto(DesignVariant variant, KitRole kitRole, String templateKey, String templateName,
		List<CustomOrderLineDto> lines) {
}
