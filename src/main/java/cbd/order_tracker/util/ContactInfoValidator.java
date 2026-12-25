package cbd.order_tracker.util;

import cbd.order_tracker.model.ContactInfo;

public final class ContactInfoValidator {

	private static final int MAX_LENGTH = 255;

	private ContactInfoValidator() {
	}

	public static void validate(ContactInfo ci) {
		if (ci == null) {
			throw new IllegalArgumentException("Contact info is required");
		}
		requireText(ci.getFullName(), "Full name");
		if (ci.getPhoneNumber() == null || !ci.getPhoneNumber().matches("^[0-9+\\s-]{6,20}$")) {
			throw new IllegalArgumentException("Phone number is required and must match format: digits, +, spaces, or dashes (6-20 chars)");
		}
		if (ci.getZipCode() == null || !ci.getZipCode().matches("^\\d{4,6}$")) {
			throw new IllegalArgumentException("Zip code is required and must be 4-6 digits");
		}
		requireText(ci.getCity(), "City");
		requireText(ci.getAddress(), "Address");
	}

	private static void requireText(String value, String label) {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException(label + " is required");
		}
		if (value.length() > MAX_LENGTH) {
			throw new IllegalArgumentException(label + " must be at most " + MAX_LENGTH + " characters");
		}
	}
}
