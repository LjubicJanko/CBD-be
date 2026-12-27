package cbd.order_tracker.model.dto.response;

import cbd.order_tracker.model.DesignType;
import cbd.order_tracker.model.ItemType;
import cbd.order_tracker.model.Sport;

import java.util.List;

public record CustomOrderDto(Sport sport, ItemType itemType, DesignType designType, String designBrief,
		boolean printTeamName, List<CustomOrderDesignDto> designs, boolean hasLogo, boolean hasReference) {
}
