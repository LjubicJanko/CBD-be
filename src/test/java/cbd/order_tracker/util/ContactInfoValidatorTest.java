package cbd.order_tracker.util;

import cbd.order_tracker.model.ContactInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.function.BiConsumer;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContactInfoValidatorTest {

	private static ContactInfo contact(String phoneNumber, String zipCode) {
		ContactInfo contact = new ContactInfo();
		contact.setFullName("Ana Anic");
		contact.setPhoneNumber(phoneNumber);
		contact.setAddress("Ulica 1");
		contact.setZipCode(zipCode);
		contact.setCity("Beograd");
		return contact;
	}

	@ParameterizedTest
	@CsvSource({"123456, 1234", "12345678901234567890, 123456"})
	void acceptsTheShortestAndLongestPhoneAndZipCode(String phoneNumber, String zipCode) {
		assertThatCode(() -> ContactInfoValidator.validate(contact(phoneNumber, zipCode))).doesNotThrowAnyException();
	}

	@ParameterizedTest
	@CsvSource({"12345, 11000", "123456789012345678901, 11000", "123456, 123", "123456, 1234567"})
	void rejectsAPhoneOrZipCodeOutsideTheLimits(String phoneNumber, String zipCode) {
		assertThatThrownBy(() -> ContactInfoValidator.validate(contact(phoneNumber, zipCode)))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void limitsNameCityAndAddressToTheColumnLength() {
		List<BiConsumer<ContactInfo, String>> setters =
				List.of(ContactInfo::setFullName, ContactInfo::setCity, ContactInfo::setAddress);
		for (BiConsumer<ContactInfo, String> setter : setters) {
			ContactInfo contact = contact("123456", "11000");
			setter.accept(contact, "a".repeat(255));
			assertThatCode(() -> ContactInfoValidator.validate(contact)).doesNotThrowAnyException();
			setter.accept(contact, "a".repeat(256));
			assertThatThrownBy(() -> ContactInfoValidator.validate(contact))
					.isInstanceOf(IllegalArgumentException.class);
		}
	}
}
