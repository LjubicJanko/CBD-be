package cbd.order_tracker.service.impl;

import cbd.order_tracker.config.TenantContext;
import cbd.order_tracker.model.OrderExecutionStatus;
import cbd.order_tracker.model.OrderRecord;
import cbd.order_tracker.model.Tenant;
import cbd.order_tracker.model.User;
import cbd.order_tracker.model.dto.request.OrderRequestDto;
import cbd.order_tracker.model.dto.response.OrderOverviewDto;
import cbd.order_tracker.model.dto.response.PageableResponse;
import cbd.order_tracker.repository.OrderRepository;
import cbd.order_tracker.repository.TenantRepository;
import cbd.order_tracker.service.OrderService;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {
		"spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.MySQLDialect",
		"spring.jpa.properties.hibernate.session_factory.statement_inspector="
				+ "cbd.order_tracker.service.impl.OrderServiceImplFetchPageableSortingTest$CapturingInspector"
})
@ActiveProfiles("test")
class OrderServiceImplFetchPageableSortingTest {

	private static final List<String> SQL = new CopyOnWriteArrayList<>();

	public static class CapturingInspector implements StatementInspector {
		@Override
		public String inspect(String sql) {
			SQL.add(sql);
			return sql;
		}
	}

	private static final LocalDate D1 = LocalDate.of(2027, 1, 5);
	private static final LocalDate D2 = LocalDate.of(2027, 1, 10);

	@Autowired
	private OrderService service;
	@Autowired
	private OrderRepository orderRepository;
	@Autowired
	private TenantRepository tenantRepository;

	private Tenant tenant;

	@BeforeEach
	void setup() {
		orderRepository.deleteAll();
		tenantRepository.deleteAll();
		tenant = tenantRepository.save(new Tenant("Acme", "acme-sort"));
		TenantContext.setSuperadmin(false);
		TenantContext.setTenantId(tenant.getId());
		SQL.clear();
		User staff = new User("Staff", "staff-sort", "pw");
		SecurityContextHolder.getContext()
				.setAuthentication(new UsernamePasswordAuthenticationToken(staff, null, List.of()));
	}

	@AfterEach
	void cleanup() {
		SecurityContextHolder.clearContext();
		TenantContext.clear();
	}

	private OrderRecord order(String name, LocalDate date, OrderExecutionStatus execution, LocalDateTime created) {
		OrderRequestDto dto = new OrderRequestDto();
		dto.setName(name);
		dto.setSalePrice(new BigDecimal("100"));
		dto.setAcquisitionCost(new BigDecimal("40"));
		dto.setPlannedEndingDate(date);
		OrderRecord r = new OrderRecord(dto);
		r.setTenant(tenant);
		r.setExecutionStatus(execution);
		r.setCreationTime(created);
		return orderRepository.save(r);
	}

	private List<String> names(String sortCriteria, String sort, List<OrderExecutionStatus> statuses, int perPage) {
		PageableResponse<OrderOverviewDto> page = service.fetchPageable(
				null, null, null, sortCriteria, sort, statuses, 0, perPage, false);
		return page.data.stream().map(OrderOverviewDto::getName).toList();
	}

	private static final List<OrderExecutionStatus> BOTH =
			List.of(OrderExecutionStatus.ACTIVE, OrderExecutionStatus.PAUSED);

	@Test
	void ordersWithoutADateGoLastWhenSortingByExpectedDateAscending() {
		LocalDateTime t = LocalDateTime.of(2026, 12, 1, 10, 0);
		order("late", D2, OrderExecutionStatus.ACTIVE, t);
		order("none", null, OrderExecutionStatus.ACTIVE, t);
		order("early", D1, OrderExecutionStatus.ACTIVE, t);

		assertThat(names("expected-date", "asc", BOTH, 10)).containsExactly("early", "late", "none");
	}

	@Test
	void ordersWithoutADateGoLastWhenSortingByExpectedDateDescending() {
		LocalDateTime t = LocalDateTime.of(2026, 12, 1, 10, 0);
		order("late", D2, OrderExecutionStatus.ACTIVE, t);
		order("none", null, OrderExecutionStatus.ACTIVE, t);
		order("early", D1, OrderExecutionStatus.ACTIVE, t);

		assertThat(names("expected-date", "desc", BOTH, 10)).containsExactly("late", "early", "none");
	}

	@Test
	void pausedOrdersComeAfterActiveOnesOnTheExpectedDateSortInBothDirections() {
		LocalDateTime t = LocalDateTime.of(2026, 12, 1, 10, 0);
		order("active-feb", LocalDate.of(2027, 2, 1), OrderExecutionStatus.ACTIVE, t);
		order("paused-jan", LocalDate.of(2027, 1, 1), OrderExecutionStatus.PAUSED, t);
		order("paused-none", null, OrderExecutionStatus.PAUSED, t);

		assertThat(names("expected-date", "asc", BOTH, 10)).containsExactly("active-feb", "paused-jan", "paused-none");
		assertThat(names("expected-date", "desc", BOTH, 10)).containsExactly("active-feb", "paused-jan", "paused-none");
	}

	@Test
	void tiesAreBrokenById() {
		LocalDateTime t = LocalDateTime.of(2026, 12, 1, 10, 0);
		OrderRecord a = order("a", D1, OrderExecutionStatus.ACTIVE, t);
		OrderRecord b = order("b", D1, OrderExecutionStatus.ACTIVE, t);
		assertThat(a.getId()).isLessThan(b.getId());

		assertThat(names("expected-date", "asc", BOTH, 10)).containsExactly("a", "b");
	}

	@Test
	void expectedDateSortEndsWithTheIdColumnAsFinalTieBreaker() {
		LocalDateTime t = LocalDateTime.of(2026, 12, 1, 10, 0);
		order("x", D1, OrderExecutionStatus.ACTIVE, t);
		SQL.clear();

		names("expected-date", "asc", BOTH, 10);

		String select = new ArrayList<>(SQL).stream()
				.filter(s -> s.toLowerCase().contains("order by"))
				.findFirst().orElseThrow().toLowerCase();
		String orderBy = select.substring(select.indexOf("order by"));
		String sortPart = orderBy.contains(" limit ") ? orderBy.substring(0, orderBy.indexOf(" limit ")) : orderBy;
		assertThat(sortPart.trim()).matches("(?s).*planned_ending_date\\s*(asc|desc)?\\s*,\\s*\\w+\\.id\\s*(asc)?");
	}

	@Test
	void creationDateSortIgnoresPausedAndMissingDates() {
		order("oldest-paused", null, OrderExecutionStatus.PAUSED, LocalDateTime.of(2026, 10, 1, 10, 0));
		order("middle", D1, OrderExecutionStatus.ACTIVE, LocalDateTime.of(2026, 11, 1, 10, 0));
		order("newest", D2, OrderExecutionStatus.ACTIVE, LocalDateTime.of(2026, 12, 1, 10, 0));

		assertThat(names("creation-date", "desc", BOTH, 10)).containsExactly("newest", "middle", "oldest-paused");
		assertThat(names("creation-date", "asc", BOTH, 10)).containsExactly("oldest-paused", "middle", "newest");
	}

	@Test
	void executionStatusesActiveHidesPausedOrdersAndTheCountsFollow() {
		LocalDateTime t = LocalDateTime.of(2026, 12, 1, 10, 0);
		for (int i = 0; i < 3; i++) {
			order("active" + i, D1, OrderExecutionStatus.ACTIVE, t);
		}
		for (int i = 0; i < 2; i++) {
			order("paused" + i, null, OrderExecutionStatus.PAUSED, t);
		}

		PageableResponse<OrderOverviewDto> activeOnly = service.fetchPageable(
				null, null, null, "expected-date", "asc", List.of(OrderExecutionStatus.ACTIVE), 0, 2, false);
		assertThat(activeOnly.totalElements).isEqualTo(3);
		assertThat(activeOnly.total).isEqualTo(2);
		assertThat(activeOnly.data).extracting(OrderOverviewDto::getExecutionStatus)
				.containsOnly(OrderExecutionStatus.ACTIVE);

		PageableResponse<OrderOverviewDto> both = service.fetchPageable(
				null, null, null, "expected-date", "asc", BOTH, 0, 2, false);
		assertThat(both.totalElements).isEqualTo(5);
		assertThat(both.total).isEqualTo(3);
	}

	@Test
	void generatedSqlIsValidForMySql8() {
		LocalDateTime t = LocalDateTime.of(2026, 12, 1, 10, 0);
		order("x", null, OrderExecutionStatus.PAUSED, t);
		SQL.clear();

		names("expected-date", "asc", BOTH, 10);

		String select = new ArrayList<>(SQL).stream()
				.filter(s -> s.toLowerCase().contains("order by"))
				.findFirst().orElseThrow().toLowerCase();
		String orderBy = select.substring(select.indexOf("order by"));
		assertThat(orderBy).doesNotContain("nulls last").doesNotContain("nulls first");
		assertThat(orderBy).contains("is null");
		assertThat(orderBy).contains("case when");
	}

	@ParameterizedTest
	@ValueSource(ints = {1, 5, 100})
	void perPageWithinRangeIsAccepted(int perPage) {
		assertThat(service.fetchPageable(null, null, null, "expected-date", "asc", BOTH, 0, perPage, false)
				.perPage).isEqualTo(perPage);
	}

	@ParameterizedTest
	@ValueSource(ints = {0, -1, 101})
	void perPageOutsideRangeIsRejected(int perPage) {
		assertThatThrownBy(() -> service.fetchPageable(null, null, null, "expected-date", "asc", BOTH, 0, perPage, false))
				.isInstanceOf(IllegalArgumentException.class);
	}
}
