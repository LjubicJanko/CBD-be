package cbd.order_tracker.controller;

import jakarta.validation.Valid;
import cbd.order_tracker.model.dto.request.BannerReqDto;
import cbd.order_tracker.model.dto.response.BannerResDto;
import cbd.order_tracker.service.BannerService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import cbd.order_tracker.model.enums.PageType;
import org.springframework.web.bind.annotation.*;

import java.util.List;


@RestController
@RequestMapping("/api/banners")
@RequiredArgsConstructor
public class BannersController {

    private final BannerService bannerService;

    @PostMapping("/create")
    @PreAuthorize("hasRole('SUPERADMIN') or hasRole('company_admin')")
    public ResponseEntity<BannerResDto> createBanner(@Valid @RequestBody BannerReqDto bannerReqDto) {
        return new ResponseEntity<>(bannerService.createBanner(bannerReqDto), HttpStatus.OK);
    }

    @PutMapping("/edit/{id}")
    @PreAuthorize("hasRole('SUPERADMIN') or hasRole('company_admin')")
    public ResponseEntity<BannerResDto> editBanner(@PathVariable Long id, @Valid @RequestBody BannerReqDto bannerReqDto) {
        return new ResponseEntity<>(bannerService.editBanner(id, bannerReqDto), HttpStatus.OK);
    }

    @GetMapping("/getAll")
    @PreAuthorize("hasRole('SUPERADMIN') or hasRole('company_admin')")
    public ResponseEntity<List<BannerResDto>> getAll() {
        return new ResponseEntity<>(bannerService.getAll(), HttpStatus.OK);
    }

    @DeleteMapping("/delete/{id}")
    @PreAuthorize("hasRole('SUPERADMIN') or hasRole('company_admin')")
    public void deleteBanner(@PathVariable Long id) {
        bannerService.deleteBanner(id);
    }

    @GetMapping("/published")
    public ResponseEntity<BannerResDto> getPublished() {
        return ResponseEntity.ok(bannerService.getPublished());
    }

    @GetMapping("/active/{tenantSlug}")
    public ResponseEntity<BannerResDto> getActiveBanner(@PathVariable String tenantSlug) {
        return ResponseEntity.ok(bannerService.getActiveBanner(tenantSlug));
    }


    @PostMapping("/publish/{id}")
    @PreAuthorize("hasRole('SUPERADMIN') or hasRole('company_admin')")
    public ResponseEntity<BannerResDto> publish(
            @PathVariable Long id,
            @Valid @RequestBody List<PageType> pages
    ) {
        return ResponseEntity.ok(bannerService.publish(id, pages));
    }

    @PostMapping("/unpublish/{id}")
    @PreAuthorize("hasRole('SUPERADMIN') or hasRole('company_admin')")
    public void unpublish(
            @PathVariable Long id
    ) {
        bannerService.unpublish(id);
    }

}
