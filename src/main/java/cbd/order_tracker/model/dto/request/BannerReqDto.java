package cbd.order_tracker.model.dto.request;

import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class BannerReqDto {
    @Size(max = 255)
    private String title;
    @Size(max = 1000)
    private String text;
    @Size(max = 255)
    private String titleEn;
    @Size(max = 1000)
    private String textEn;
}
