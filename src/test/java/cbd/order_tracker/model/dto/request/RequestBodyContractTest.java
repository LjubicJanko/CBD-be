package cbd.order_tracker.model.dto.request;

import cbd.order_tracker.model.OrderPriority;
import cbd.order_tracker.model.OrderStatus;
import cbd.order_tracker.model.PaymentMethod;
import cbd.order_tracker.model.dto.response.PaymentDto;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The request DTOs that replaced entity / Map request bodies accept the JSON the frontend
 * already sends (same property names as the entities had). The mapper mirrors Spring Boot's
 * defaults: java.time support and unknown properties ignored.
 */
class RequestBodyContractTest {

	private final ObjectMapper mapper = JsonMapper.builder()
			.findAndAddModules()
			.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
			.build();

	@Test
	void orderBodyKeepsTheOrderRecordPropertyNames() throws Exception {
		String json = """
				{"id": 99, "name": "Dres", "description": "10 kom", "note": "n", "internalNote": true,
				 "plannedEndingDate": "2026-12-24", "legalEntity": true, "acquisitionCost": 40,
				 "salePrice": 100, "priority": "HIGH", "status": "DONE", "amountPaid": 1000}
				""";

		OrderRequestDto dto = mapper.readValue(json, OrderRequestDto.class);

		assertThat(dto.getName()).isEqualTo("Dres");
		assertThat(dto.getDescription()).isEqualTo("10 kom");
		assertThat(dto.getNote()).isEqualTo("n");
		assertThat(dto.getInternalNote()).isTrue();
		assertThat(dto.getPlannedEndingDate()).isEqualTo(LocalDate.parse("2026-12-24"));
		assertThat(dto.isLegalEntity()).isTrue();
		assertThat(dto.getAcquisitionCost()).isEqualByComparingTo("40");
		assertThat(dto.getSalePrice()).isEqualByComparingTo("100");
		assertThat(dto.getPriority()).isEqualTo(OrderPriority.HIGH);
	}

	@Test
	void editPaymentBodyKeepsThePaymentPropertyNames() throws Exception {
		String json = """
				{"id": 5, "payer": "Marko", "amount": 12.50, "paymentDate": "2026-09-01",
				 "paymentMethod": "CASH", "note": "x"}
				""";

		EditPaymentRequestDto dto = mapper.readValue(json, EditPaymentRequestDto.class);

		assertThat(dto.getId()).isEqualTo(5L);
		assertThat(dto.getPayer()).isEqualTo("Marko");
		assertThat(dto.getAmount()).isEqualByComparingTo("12.50");
		assertThat(dto.getPaymentDate()).isEqualTo(LocalDate.parse("2026-09-01"));
		assertThat(dto.getPaymentMethod()).isEqualTo(PaymentMethod.CASH);
		assertThat(dto.getNote()).isEqualTo("x");
	}

	@Test
	void changeStatusBodyKeepsTheMapKeys() throws Exception {
		String json = """
				{"closingComment": "ok", "postalCode": "RR1", "postalService": "post", "printFilesUrl": "https://example.com/f",
				 "expectedStatus": "PRINTING"}
				""";

		ChangeStatusRequestDto dto = mapper.readValue(json, ChangeStatusRequestDto.class);

		assertThat(dto.getClosingComment()).isEqualTo("ok");
		assertThat(dto.getPostalCode()).isEqualTo("RR1");
		assertThat(dto.getPostalService()).isEqualTo("post");
		assertThat(dto.getPrintFilesUrl()).isEqualTo("https://example.com/f");
		assertThat(dto.getExpectedStatus()).isEqualTo(OrderStatus.PRINTING);
	}

	@Test
	void changeStatusBodyRequiresTheExpectedStage() {
		try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
			assertThat(factory.getValidator().validate(new ChangeStatusRequestDto()))
					.extracting(violation -> violation.getPropertyPath().toString())
					.containsExactly("expectedStatus");
		}
	}

	@Test
	void paymentsListSerializesWithThePaymentEntityPropertyNames() {
		PaymentDto dto = new PaymentDto(5L, "Marko", new BigDecimal("1"), LocalDate.parse("2026-09-01"), PaymentMethod.CASH, null);

		assertThat(mapper.valueToTree(dto).fieldNames()).toIterable()
				.containsExactlyInAnyOrder("id", "payer", "amount", "paymentDate", "paymentMethod", "note");
	}
}
