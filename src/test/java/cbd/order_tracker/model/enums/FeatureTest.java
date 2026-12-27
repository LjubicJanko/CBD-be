package cbd.order_tracker.model.enums;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class FeatureTest {

	@Test
	void eachFeatureKeepsItsKey() {
		assertThat(Arrays.stream(Feature.values()).collect(Collectors.toMap(Enum::name, Feature::getKey)))
				.containsExactlyInAnyOrderEntriesOf(Map.of(
						"ORDERS", "orders",
						"ORDER_EXTENSION", "order-extension",
						"CUSTOM_ORDER", "custom-order",
						"BANNERS", "banners",
						"ATTENDANCE", "attendance",
						"ATTENDANCE_GEOFENCE", "attendance-geofence",
						"REPORTS", "reports",
						"THEMING", "theming"));
	}

	@Test
	void onlyPublicPageFeaturesAreShownToAnonymousCallers() {
		assertThat(Feature.PUBLIC_KEYS)
				.containsExactlyInAnyOrder("order-extension", "custom-order", "banners", "theming");
	}
}
