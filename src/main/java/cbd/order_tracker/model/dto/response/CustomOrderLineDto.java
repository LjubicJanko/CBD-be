package cbd.order_tracker.model.dto.response;

import cbd.order_tracker.model.GarmentSize;

public record CustomOrderLineDto(GarmentSize size, int quantity, String playerName, String number) {
}
