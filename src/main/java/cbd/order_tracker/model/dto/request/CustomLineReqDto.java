package cbd.order_tracker.model.dto.request;

import cbd.order_tracker.model.GarmentSize;
import cbd.order_tracker.validation.EnumNameDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CustomLineReqDto {
	@NotNull
	@JsonDeserialize(using = EnumNameDeserializer.class)
	private GarmentSize size;
	@NotNull
	@Min(1)
	@Max(500)
	private Integer quantity;
	@Size(max = 20)
	private String playerName;
	@Pattern(regexp = "[0-9]{1,2}")
	private String number;
}
