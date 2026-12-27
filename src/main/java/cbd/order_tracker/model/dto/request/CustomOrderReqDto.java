package cbd.order_tracker.model.dto.request;

import cbd.order_tracker.model.ContactInfo;
import cbd.order_tracker.model.DesignType;
import cbd.order_tracker.model.ItemType;
import cbd.order_tracker.model.Sport;
import cbd.order_tracker.validation.EnumNameDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class CustomOrderReqDto {
	@NotBlank
	@Size(max = 100)
	private String name;
	@NotNull
	@JsonDeserialize(using = EnumNameDeserializer.class)
	private Sport sport;
	@NotNull
	@JsonDeserialize(using = EnumNameDeserializer.class)
	private ItemType itemType;
	@NotNull
	@JsonDeserialize(using = EnumNameDeserializer.class)
	private DesignType designType;
	@Size(max = 2000)
	private String designBrief;
	private boolean printTeamName;
	@NotEmpty
	@Size(max = 4)
	private List<@NotNull @Valid CustomDesignReqDto> designs;
	@NotNull
	private ContactInfo contactInfo;
}
