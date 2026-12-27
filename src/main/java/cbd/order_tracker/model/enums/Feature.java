package cbd.order_tracker.model.enums;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

public enum Feature {
	ORDERS("orders"),
	ORDER_EXTENSION("order-extension"),
	CUSTOM_ORDER("custom-order"),
	BANNERS("banners"),
	ATTENDANCE("attendance"),
	ATTENDANCE_GEOFENCE("attendance-geofence"),
	REPORTS("reports"),
	THEMING("theming");

	private final String key;

	Feature(String key) {
		this.key = key;
	}

	public String getKey() {
		return key;
	}

	public static final Set<String> KEYS = Arrays.stream(values())
			.map(Feature::getKey)
			.collect(Collectors.toUnmodifiableSet());

	public static final Set<String> PUBLIC_KEYS = Set.of(ORDER_EXTENSION.key, CUSTOM_ORDER.key, BANNERS.key, THEMING.key);

	public static Set<String> publicKeysOf(Set<String> enabled) {
		return enabled.stream()
				.filter(PUBLIC_KEYS::contains)
				.filter(key -> !CUSTOM_ORDER.key.equals(key) || enabled.contains(ORDERS.key))
				.collect(Collectors.toCollection(LinkedHashSet::new));
	}

	public static Set<String> defaultKeys() {
		return new LinkedHashSet<>(Set.of(ORDERS.key, ORDER_EXTENSION.key, BANNERS.key));
	}

	public static boolean isValidKey(String key) {
		return KEYS.contains(key);
	}
}
