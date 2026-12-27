package cbd.order_tracker.config;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CorsOriginsTest {

	private static final List<String> BUILT_IN = List.of(
			"http://localhost:5173",
			"http://192.168.1.14:5173",
			"https://192.168.1.14:5173",
			"https://cbd-fe.vercel.app",
			"https://cbd-fe-ljubicjankos-projects.vercel.app");

	private static ResultActions preflight(MockMvc mvc, String origin) throws Exception {
		return mvc.perform(options("/api/public/tenants/acme")
				.header(HttpHeaders.ORIGIN, origin)
				.header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"));
	}

	private static void assertAllowed(MockMvc mvc, String origin) throws Exception {
		preflight(mvc, origin)
				.andExpect(status().isOk())
				.andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, origin));
	}

	private static void assertRefused(MockMvc mvc, String origin) throws Exception {
		preflight(mvc, origin)
				.andExpect(status().isForbidden())
				.andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
	}

	@Nested
	@SpringBootTest
	@AutoConfigureMockMvc
	@ActiveProfiles("test")
	class ByDefault {

		@Autowired
		private MockMvc mvc;
		@Autowired
		private SecurityConfiguration securityConfiguration;

		@Test
		void onlyTheBuiltInOriginsAreAllowed() throws Exception {
			assertThat(securityConfiguration.corsConfigurationSource()
					.getCorsConfiguration(new MockHttpServletRequest("GET", "/api/public/tenants/acme"))
					.getAllowedOrigins()).containsExactlyElementsOf(BUILT_IN);
			for (String origin : BUILT_IN) {
				assertAllowed(mvc, origin);
			}
			assertRefused(mvc, "https://staging.example.com");
		}
	}

	@Nested
	@SpringBootTest(properties = "APP_CORS_ADDITIONAL_ORIGINS= https://staging.example.com, ,https://preview.example.com,")
	@AutoConfigureMockMvc
	@ActiveProfiles("test")
	class WithAdditionalOrigins {

		@Autowired
		private MockMvc mvc;

		@Test
		void configuredOriginsAreAllowedNextToTheBuiltInOnes() throws Exception {
			assertAllowed(mvc, "https://staging.example.com");
			assertAllowed(mvc, "https://preview.example.com");
			assertAllowed(mvc, "https://cbd-fe.vercel.app");
		}

		@Test
		void anUnlistedOriginIsRefused() throws Exception {
			assertRefused(mvc, "https://other.example.com");
			assertRefused(mvc, "https://staging.example.com.evil.test");
		}
	}

	@ParameterizedTest
	@ValueSource(strings = {"*", "https://*.vercel.app"})
	void aWildcardStopsStartup(String origin) {
		assertThatThrownBy(() -> new SecurityConfiguration(null, null, null, List.of("https://a.example.com", origin)))
				.isInstanceOf(IllegalStateException.class);
	}
}
