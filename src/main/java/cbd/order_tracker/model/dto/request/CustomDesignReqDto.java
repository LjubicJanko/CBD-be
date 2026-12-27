package cbd.order_tracker.model.dto.request;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
public class CustomDesignReqDto extends CustomDesignEditReqDto {
	@Pattern(regexp = "[a-z0-9-]{1,50}")
	private String templateKey;
	@Size(max = 100)
	private String templateName;
}
