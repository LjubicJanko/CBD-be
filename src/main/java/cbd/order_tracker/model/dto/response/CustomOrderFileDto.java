package cbd.order_tracker.model.dto.response;

public record CustomOrderFileDto(byte[] bytes, String contentType, String fileName) {
}
