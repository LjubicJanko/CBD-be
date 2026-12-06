package cbd.order_tracker.model;

import cbd.order_tracker.model.dto.request.BannerReqDto;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.SQLRestriction;

import java.util.ArrayList;
import java.util.List;

@Data
@Entity
@AllArgsConstructor
@NoArgsConstructor
@SQLRestriction("deleted = false")
public class Banner {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String title;

    @Column(length = 1000)
    private String text;

    @Column(name = "title_en")
    private String titleEn;

    @Column(name = "text_en", length = 1000)
    private String textEn;

    @OneToMany(mappedBy = "banner", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<BannerPlacement> placements = new ArrayList<>();

    private boolean deleted = false;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id")
    @JsonIgnore
    private Tenant tenant;

    public Banner(BannerReqDto bannerReqDto) {
        this.updateContent(bannerReqDto);
        this.deleted = false;
    }

    /**
     * Replaces the banner's texts with the request's. Serbian title/text are stored as sent;
     * the optional English ones are trimmed, and stored as null when missing or blank.
     */
    public void updateContent(BannerReqDto bannerReqDto) {
        this.setTitle(bannerReqDto.getTitle());
        this.setText(bannerReqDto.getText());
        this.setTitleEn(blankToNull(bannerReqDto.getTitleEn()));
        this.setTextEn(blankToNull(bannerReqDto.getTextEn()));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
