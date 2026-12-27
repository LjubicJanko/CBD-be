package cbd.order_tracker.config;

import cbd.order_tracker.model.Tenant;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class FeatureGuard {

	public void requireFeature(String featureKey) {
		if (TenantContext.isSuperadmin()) {
			return;
		}
		Set<String> features = TenantContext.getFeatures();
		if (features == null || !features.contains(featureKey)) {
			throw new AccessDeniedException("Feature '" + featureKey + "' is not enabled for this tenant");
		}
	}

	public boolean hasFeature(Tenant tenant, String featureKey) {
		Set<String> features = tenant != null ? tenant.getFeatures() : null;
		return features != null && features.contains(featureKey);
	}

	public void requireFeature(Tenant tenant, String featureKey) {
		if (!hasFeature(tenant, featureKey)) {
			throw new AccessDeniedException("Feature '" + featureKey + "' is not enabled for this tenant");
		}
	}
}
