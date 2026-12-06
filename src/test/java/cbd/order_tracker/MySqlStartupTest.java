package cbd.order_tracker;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Starts the whole application the way production does: real MySQL 8, every Flyway migration
 * from V1, then Hibernate validating the entities against the migrated schema. Catches broken
 * migrations, schema drift between entities and migrations, and bad JPQL at startup.
 *
 * <p>Needs Docker; skipped (not failed) where Docker isn't available. The H2-based
 * {@link OrderTrackerApplicationTests} covers context wiring without Docker.
 */
@SpringBootTest(properties = {
		"spring.flyway.enabled=true",
		"spring.jpa.hibernate.ddl-auto=validate",
		"spring.jpa.show-sql=false",
		"security.jwt.secret-key=dGVzdC1vbmx5LXNlY3JldC1rZXktZm9yLWNvbnRleHQtbG9hZHMtMDAwMDAwMA=="
})
@Testcontainers(disabledWithoutDocker = true)
class MySqlStartupTest {

	@Container
	static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0");

	@DynamicPropertySource
	static void datasource(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
		registry.add("spring.datasource.username", MYSQL::getUsername);
		registry.add("spring.datasource.password", MYSQL::getPassword);
	}

	@Autowired
	private JdbcTemplate jdbc;

	@Test
	void allMigrationsApplyAndTheEntitiesMatchTheSchema() {
		Integer failed = jdbc.queryForObject(
				"SELECT COUNT(*) FROM flyway_schema_history WHERE success = 0", Integer.class);
		String latest = jdbc.queryForObject(
				"SELECT version FROM flyway_schema_history WHERE success = 1 ORDER BY installed_rank DESC LIMIT 1",
				String.class);

		assertThat(failed).isZero();
		assertThat(latest).isNotBlank();
	}
}
