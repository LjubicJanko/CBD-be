package cbd.order_tracker.util;

import cbd.order_tracker.model.CustomOrder;
import cbd.order_tracker.model.CustomOrderDesign;
import cbd.order_tracker.model.FileKind;
import cbd.order_tracker.model.dto.response.CustomOrderDesignDto;
import cbd.order_tracker.model.dto.response.CustomOrderDto;
import cbd.order_tracker.model.dto.response.CustomOrderLineDto;

import java.util.Set;

public class CustomOrderMapper {

	private CustomOrderMapper() {
	}

	public static CustomOrderDto toDto(CustomOrder customOrder, Set<FileKind> files) {
		return new CustomOrderDto(customOrder.getSport(), customOrder.getItemType(), customOrder.getDesignType(),
				customOrder.getDesignBrief(), customOrder.isPrintTeamName(),
				customOrder.getDesigns().stream().map(CustomOrderMapper::toDto).toList(),
				files.contains(FileKind.LOGO), files.contains(FileKind.REFERENCE));
	}

	private static CustomOrderDesignDto toDto(CustomOrderDesign design) {
		return new CustomOrderDesignDto(design.getVariant(), design.getKitRole(), design.getTemplateKey(),
				design.getTemplateName(), design.getLines().stream()
						.map(line -> new CustomOrderLineDto(line.getSize(), line.getQuantity(), line.getPlayerName(),
								line.getNumber()))
						.toList());
	}
}
