package cbd.order_tracker.util;

import java.util.Arrays;
import java.util.Optional;

public enum UploadedImageType {
	PNG("image/png", "png"),
	JPEG("image/jpeg", "jpg"),
	WEBP("image/webp", "webp");

	private static final byte[] PNG_MAGIC = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
	private static final byte[] JPEG_MAGIC = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
	private static final byte[] RIFF_MAGIC = {'R', 'I', 'F', 'F'};
	private static final byte[] WEBP_MAGIC = {'W', 'E', 'B', 'P'};
	private static final int WEBP_MAGIC_OFFSET = 8;

	private final String contentType;
	private final String extension;

	UploadedImageType(String contentType, String extension) {
		this.contentType = contentType;
		this.extension = extension;
	}

	public String getContentType() {
		return contentType;
	}

	public String getExtension() {
		return extension;
	}

	public static Optional<UploadedImageType> detect(byte[] bytes) {
		if (matches(bytes, 0, PNG_MAGIC)) {
			return Optional.of(PNG);
		}
		if (matches(bytes, 0, JPEG_MAGIC)) {
			return Optional.of(JPEG);
		}
		if (matches(bytes, 0, RIFF_MAGIC) && matches(bytes, WEBP_MAGIC_OFFSET, WEBP_MAGIC)) {
			return Optional.of(WEBP);
		}
		return Optional.empty();
	}

	public static Optional<UploadedImageType> ofContentType(String contentType) {
		return Arrays.stream(values()).filter(type -> type.contentType.equals(contentType)).findFirst();
	}

	private static boolean matches(byte[] bytes, int offset, byte[] magic) {
		return bytes.length >= offset + magic.length
				&& Arrays.equals(bytes, offset, offset + magic.length, magic, 0, magic.length);
	}
}
