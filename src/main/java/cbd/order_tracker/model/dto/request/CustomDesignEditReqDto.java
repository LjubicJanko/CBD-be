package cbd.order_tracker.model.dto.request;

import cbd.order_tracker.model.DesignVariant;
import cbd.order_tracker.model.KitRole;
import cbd.order_tracker.validation.EnumNameDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class CustomDesignEditReqDto {
	@NotNull
	@JsonDeserialize(using = EnumNameDeserializer.class)
	private DesignVariant variant;
	@NotNull
	@JsonDeserialize(using = EnumNameDeserializer.class)
	private KitRole kitRole;
	@NotEmpty
	@Size(max = 100)
	private List<@NotNull @Valid CustomLineReqDto> lines;
}
