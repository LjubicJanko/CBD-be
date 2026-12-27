package cbd.order_tracker.controller;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.util.LinkedMultiValueMap;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class CustomerOrderUploadLimitTest {

	@Autowired
	private TestRestTemplate rest;

	private static ByteArrayResource file(int size) {
		return new ByteArrayResource(new byte[size]) {
			@Override
			public String getFilename() {
				return "logo.png";
			}
		};
	}

	@ParameterizedTest
	@CsvSource({"1, 1048577", "4, 1000000", "1, 5000000"})
	void tooLargeUploadsAreRejected(int files, int size) {
		LinkedMultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
		for (int i = 0; i < files; i++) {
			body.add(i == 0 ? "logo" : "extra" + i, file(size));
		}

		ResponseEntity<String> response = rest.postForEntity("/api/public/custom-orders/acme", body, String.class);

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
	}

	@ParameterizedTest
	@ValueSource(strings = {"multipart/form-data", "multipart/form-data; boundary=missing"})
	void aMalformedMultipartBodyIsABadRequest(String contentType) {
		HttpHeaders headers = new HttpHeaders();
		headers.set(HttpHeaders.CONTENT_TYPE, contentType);

		ResponseEntity<String> response = rest.postForEntity("/api/public/custom-orders/acme",
				new HttpEntity<>("--missing\r\nContent-Disposition: form-data; name=\"order\"\r\n\r\n{", headers),
				String.class);

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
		assertThat(response.getBody()).contains("The multipart request is malformed");
	}

	@ParameterizedTest
	@CsvSource({"3, 1000000"})
	void anUploadWithinTheLimitsReachesValidation(int files, int size) {
		LinkedMultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
		for (int i = 0; i < files; i++) {
			body.add("extra" + i, file(size));
		}

		ResponseEntity<String> response = rest.postForEntity("/api/public/custom-orders/acme", body, String.class);

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
	}
}
