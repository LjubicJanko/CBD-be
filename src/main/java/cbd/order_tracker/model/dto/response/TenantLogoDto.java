package cbd.order_tracker.model.dto.response;

/** A tenant's logo image as served by {@code GET /api/public/tenants/{slug}/logo}. */
public record TenantLogoDto(byte[] bytes, String contentType) {
}
