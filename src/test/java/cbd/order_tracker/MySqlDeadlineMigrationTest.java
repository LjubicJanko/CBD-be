package cbd.order_tracker;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
class MySqlDeadlineMigrationTest {

	@Container
	static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0");

	private Flyway flyway(String target) {
		return Flyway.configure()
				.dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
				.baselineOnMigrate(true)
				.baselineVersion("1")
				.target(target)
				.load();
	}

	@Test
	void v11OnAnExistingDatabaseAddsTheColumnsAndMarksAlreadyLateOrdersAsAlerted() {
		JdbcTemplate jdbc = new JdbcTemplate(
				new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()));
		flyway("10").migrate();
		String insert = "INSERT INTO order_record (name, deleted, extension, legal_entity, status, execution_status, "
				+ "planned_ending_date) VALUES (?, ?, 0, 0, ?, ?, DATE_ADD(CURRENT_DATE, INTERVAL ? DAY))";
		jdbc.update(insert, "late", false, "SEWING", "ACTIVE", -1);
		jdbc.update(insert, "late-done", false, "DONE", "ARCHIVED", -10);
		jdbc.update(insert, "today", false, "SEWING", "ACTIVE", 0);
		jdbc.update(insert, "future", false, "SEWING", "ACTIVE", 5);
		jdbc.update(insert, "late-deleted", true, "SEWING", "ACTIVE", -1);

		flyway("11").migrate();

		assertThat(jdbc.queryForList("SELECT name FROM order_record WHERE late_alerted_for = planned_ending_date",
				String.class)).containsExactlyInAnyOrder("late", "late-done");
		assertThat(jdbc.queryForList("SELECT name FROM order_record WHERE late_alerted_for IS NULL", String.class))
				.containsExactlyInAnyOrder("today", "future", "late-deleted");
		List<Map<String, Object>> columns = jdbc.queryForList(
				"SELECT table_name AS t, column_name AS c, is_nullable AS n, data_type AS d FROM information_schema.columns "
						+ "WHERE table_schema = DATABASE() AND column_name IN "
						+ "('late_alerted_for', 'at_risk_alerted_for', 'due_date')");
		assertThat(columns).extracting(row -> row.get("t") + "." + row.get("c") + " " + row.get("d") + " " + row.get("n"))
				.containsExactlyInAnyOrder("order_record.late_alerted_for date YES",
						"order_record.at_risk_alerted_for date YES", "notification.due_date date YES");
	}
}
