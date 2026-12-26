package cbd.order_tracker.controller;

import cbd.order_tracker.model.OrderRecord;
import cbd.order_tracker.model.OrderStatus;
import cbd.order_tracker.model.User;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class StageMoveConflictIntegrationTest extends AbstractStageMoveIntegrationTest {

	private JsonNode assertRefused(User as, OrderRecord order, String body, int expectedStatus) throws Exception {
		Map<String, List<Map<String, Object>>> before = snapshot();
		JsonNode response = json(move(as, order, body).andExpect(status().is(expectedStatus)));
		assertThat(snapshot()).isEqualTo(before);
		return response;
	}

	@Test
	void matchingExpectedStageMovesTheOrderByOneStage() throws Exception {
		OrderRecord order = order(OrderStatus.PRINTING);

		move(admin, order, expecting(OrderStatus.PRINTING)).andExpect(status().isOk());

		assertMovedOnceFromPrintingToSewing(order);
	}

	@ParameterizedTest
	@ValueSource(strings = {"{}", "{\"expectedStatus\":null}", "{\"closingComment\":\"finished\"}"})
	void requestWithoutTheExpectedStageIsABadRequestAndChangesNothing(String body) throws Exception {
		JsonNode problem = assertRefused(admin, order(OrderStatus.PRINTING), body, 400);

		assertThat(problem.get("description").asText()).contains("expectedStatus");
	}

	@Test
	void unknownExpectedStageIsABadRequestAndChangesNothing() throws Exception {
		assertRefused(admin, order(OrderStatus.PRINTING), "{\"expectedStatus\":\"PAINTING\"}", 400);
	}

	@Test
	void staleExpectedStageIsRefusedWithTheCurrentStageAndChangesNothing() throws Exception {
		OrderRecord order = order(OrderStatus.SEWING);

		JsonNode problem = assertRefused(admin, order, expecting(OrderStatus.PRINTING), 409);

		assertThat(problem.get("detail").asText()).contains("already moved", "SEWING");
		assertThat(problem.get("description").asText()).contains("already moved", "SEWING");
	}

	@Test
	void theSameMoveSentTwiceMovesTheOrderOnce() throws Exception {
		OrderRecord order = order(OrderStatus.PRINTING);

		move(admin, order, expecting(OrderStatus.PRINTING)).andExpect(status().isOk());
		move(admin, order, expecting(OrderStatus.PRINTING)).andExpect(status().isConflict());

		assertMovedOnceFromPrintingToSewing(order);
	}

	@Test
	void softDeletedOrderIsNotFoundEvenWithAStaleStage() throws Exception {
		OrderRecord order = order(OrderStatus.SEWING);
		order.setDeleted(true);
		orderRepository.save(order);

		assertRefused(admin, order, expecting(OrderStatus.PRINTING), 404);
	}

	@Test
	void orderOfAnotherTenantIsDeniedWithoutNamingItsStage() throws Exception {
		OrderRecord foreign = order(OrderStatus.SEWING, other);

		JsonNode problem = assertRefused(admin, foreign, expecting(OrderStatus.PRINTING), 403);

		assertThat(problem.get("detail").asText()).isEqualTo("Cross-tenant access denied");
		assertThat(problem.toString()).doesNotContain("SEWING");
	}

	@Test
	void staleStageIsReportedBeforeAMissingPrivilege() throws Exception {
		assertRefused(bystander, order(OrderStatus.SEWING), expecting(OrderStatus.PRINTING), 409);
	}

	@Test
	void missingPrivilegeWithAMatchingStageIsForbidden() throws Exception {
		assertRefused(bystander, order(OrderStatus.SEWING), expecting(OrderStatus.SEWING), 403);
	}

	@Test
	void staleMoveOnAFinishedOrderIsAConflict() throws Exception {
		assertRefused(admin, order(OrderStatus.DONE), expecting(OrderStatus.SHIPPED), 409);
	}

	@Test
	void finishedOrderHasNoFurtherStage() throws Exception {
		assertRefused(admin, order(OrderStatus.DONE), expecting(OrderStatus.DONE), 400);
	}

	@Test
	void staleStageIsReportedBeforeAnInvalidPrintFilesLink() throws Exception {
		assertRefused(admin, order(OrderStatus.PRINT_READY),
				"{\"expectedStatus\":\"DESIGN\",\"printFilesUrl\":\"nonsense\"}", 409);
	}

	@Test
	void invalidPrintFilesLinkWithAMatchingStageIsABadRequest() throws Exception {
		assertRefused(admin, order(OrderStatus.DESIGN),
				"{\"expectedStatus\":\"DESIGN\",\"printFilesUrl\":\"nonsense\"}", 400);
	}
}
