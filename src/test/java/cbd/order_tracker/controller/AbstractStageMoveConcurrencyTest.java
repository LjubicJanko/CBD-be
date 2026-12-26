package cbd.order_tracker.controller;

import cbd.order_tracker.model.OrderRecord;
import cbd.order_tracker.model.OrderStatus;
import cbd.order_tracker.util.UserUtil;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.MediaType;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

abstract class AbstractStageMoveConcurrencyTest extends AbstractStageMoveIntegrationTest {

	private static final long OVERLAP_WINDOW_MILLIS = 500;
	private static final long MOVE_START_MILLIS = 2000;

	@SpyBean
	private UserUtil userUtil;
	@Autowired
	private PlatformTransactionManager transactionManager;

	private int moveStatus(OrderRecord order, String body) {
		try {
			return statusOf(move(admin, order, body));
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	private List<Integer> moveTwiceSimultaneously(OrderRecord order, String body) {
		CountDownLatch bothPastTheStageCheck = new CountDownLatch(2);
		Set<Thread> held = ConcurrentHashMap.newKeySet();
		doAnswer(invocation -> {
			if (held.add(Thread.currentThread())) {
				bothPastTheStageCheck.countDown();
				bothPastTheStageCheck.await(OVERLAP_WINDOW_MILLIS, TimeUnit.MILLISECONDS);
			}
			return invocation.callRealMethod();
		}).when(userUtil).getCurrentUserRoles();

		ExecutorService executor = Executors.newFixedThreadPool(2);
		List<CompletableFuture<Integer>> moves = IntStream.range(0, 2)
				.mapToObj(i -> CompletableFuture.supplyAsync(() -> moveStatus(order, body), executor))
				.toList();
		List<Integer> statuses = moves.stream().map(CompletableFuture::join).toList();
		executor.shutdown();
		return statuses;
	}

	@Test
	void ofTwoSimultaneousMovesExactlyOneSucceeds() {
		OrderRecord order = order(OrderStatus.PRINTING);

		assertThat(moveTwiceSimultaneously(order, expecting(OrderStatus.PRINTING))).containsExactlyInAnyOrder(200, 409);

		assertMovedOnceFromPrintingToSewing(order);
	}

	@Test
	void aMoveThatWaitsForAnotherChangeClosesTheNewestHistoryRow() {
		OrderRecord order = order(OrderStatus.PRINTING);

		CompletableFuture<Integer> move = new TransactionTemplate(transactionManager).execute(tx -> {
			orderRepository.findByIdForUpdate(order.getId()).orElseThrow();
			CompletableFuture<Integer> waiting =
					CompletableFuture.supplyAsync(() -> moveStatus(order, expecting(OrderStatus.PRINTING)));
			assertThatThrownBy(() -> waiting.get(MOVE_START_MILLIS, TimeUnit.MILLISECONDS))
					.isInstanceOf(TimeoutException.class);
			jdbc.update("INSERT INTO order_status_history (order_id, execution_status) VALUES (?, 'ACTIVE')", order.getId());
			return waiting;
		});

		assertThat(move.join()).isEqualTo(200);
		assertThat(jdbc.queryForList("SELECT COALESCE(closing_comment, 'none') FROM order_status_history " +
				"WHERE order_id = ? ORDER BY id", String.class, order.getId()))
				.containsExactly("none", "finished", "none");
	}

	@Test
	void orderEditOverlappingAMoveKeepsBoth() throws Exception {
		OrderRecord order = order(OrderStatus.PRINTING);
		Thread editor = Thread.currentThread();
		AtomicBoolean moved = new AtomicBoolean();
		doAnswer(invocation -> {
			if (Thread.currentThread() == editor && moved.compareAndSet(false, true)) {
				assertThat(CompletableFuture.supplyAsync(() -> moveStatus(order, expecting(OrderStatus.PRINTING))).get(20, TimeUnit.SECONDS))
						.isEqualTo(200);
			}
			return invocation.callRealMethod();
		}).when(userUtil).getCurrentUserRoles();

		call(admin, put("/api/orders/" + order.getId()).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"edited\",\"description\":\"red\",\"salePrice\":120,\"acquisitionCost\":40}"))
				.andExpect(status().isOk());

		assertThat(moved).isTrue();
		assertThat(column(order, "name")).isEqualTo("edited");
		assertThat(column(order, "description")).isEqualTo("red");
		assertThat(column(order, "status")).isEqualTo("SEWING");
	}
}
