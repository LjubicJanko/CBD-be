package cbd.order_tracker.model.dto.request;

import cbd.order_tracker.model.ContactInfo;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class CustomOrderEditReqDto {
	@NotBlank
	@Size(max = 100)
	private String name;
	private boolean printTeamName;
	@Size(max = 2000)
	private String designBrief;
	@NotEmpty
	@Size(max = 4)
	private List<@NotNull @Valid CustomDesignEditReqDto> designs;
	@NotNull
	private ContactInfo contactInfo;
}
