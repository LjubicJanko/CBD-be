package cbd.order_tracker.controller;

import cbd.order_tracker.model.dto.response.OrderDTO;
import cbd.order_tracker.model.OrderStatus;
import cbd.order_tracker.model.dto.request.ChangeStatusRequestDto;
import cbd.order_tracker.model.dto.request.EditPrintFilesUrlDto;
import cbd.order_tracker.service.OrderService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Both tests verify the {@code @PreAuthorize} annotation by reflection. They do NOT verify the
 * Spring Security interception itself (not evaluated in plain unit tests or MockMvc standaloneSetup,
 * and no database-free security slice is available here).
 */
class OrderControllerPrintFilesUrlTest {

	private static final String EXPECTED = "hasAnyRole('company_admin','SUPERADMIN')";

	private static PreAuthorize annotation() throws NoSuchMethodException {
		Method m = OrderController.class.getMethod("editPrintFilesUrl", Long.class, EditPrintFilesUrlDto.class);
		return m.getAnnotation(PreAuthorize.class);
	}

	@Test
	void nonAdminCannotEditTheLinkAnnotationRestrictsToAdminRoles() throws NoSuchMethodException {
		PreAuthorize pre = annotation();

		assertThat(pre).isNotNull();
		assertThat(pre.value()).isEqualTo(EXPECTED);
	}

	@Test
	void superadminCanEditTheLinkExpressionIncludesSuperadminRole() throws NoSuchMethodException {
		assertThat(annotation().value()).contains("'SUPERADMIN'");
	}

	// --- controller pass-through (mocked service) ---

	private final OrderService service = mock(OrderService.class);
	private final OrderController controller = new OrderController(service);

	@Test
	void changeStatusPassesAllBodyValuesIncludingPrintFilesUrlToTheService() {
		OrderDTO dto = new OrderDTO();
		when(service.changeStatus(5L, "ready", "ABC123", "post", "https://example.com/f", OrderStatus.DESIGN)).thenReturn(dto);
		ChangeStatusRequestDto body = new ChangeStatusRequestDto();
		body.setClosingComment("ready");
		body.setPostalCode("ABC123");
		body.setPostalService("post");
		body.setPrintFilesUrl("https://example.com/f");
		body.setExpectedStatus(OrderStatus.DESIGN);

		OrderDTO result = controller.changeStatus(5L, body);

		assertThat(result).isSameAs(dto);
		verify(service).changeStatus(5L, "ready", "ABC123", "post", "https://example.com/f", OrderStatus.DESIGN);
	}

	@Test
	void changeStatusPassesNullPrintFilesUrlWhenTheKeyIsAbsent() {
		ChangeStatusRequestDto body = new ChangeStatusRequestDto();
		body.setExpectedStatus(OrderStatus.PRINTING);

		controller.changeStatus(5L, body);

		verify(service).changeStatus(5L, null, null, null, null, OrderStatus.PRINTING);
	}

	@Test
	void changeStatusPassesABlankPrintFilesUrlThroughUnchanged() {
		ChangeStatusRequestDto body = new ChangeStatusRequestDto();
		body.setPrintFilesUrl("   ");
		body.setExpectedStatus(OrderStatus.DESIGN);
		controller.changeStatus(5L, body);

		verify(service).changeStatus(5L, null, null, null, "   ", OrderStatus.DESIGN);
	}

	@Test
	void editPrintFilesUrlReturns200WithTheServiceDtoAndPassesIdAndUrlThrough() {
		OrderDTO dto = new OrderDTO();
		EditPrintFilesUrlDto request = new EditPrintFilesUrlDto();
		request.setPrintFilesUrl("https://example.com/new");
		when(service.editPrintFilesUrl(7L, request)).thenReturn(dto);

		ResponseEntity<OrderDTO> response = controller.editPrintFilesUrl(7L, request);

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
		assertThat(response.getBody()).isSameAs(dto);
		verify(service).editPrintFilesUrl(7L, request);
		assertThat(request.getPrintFilesUrl()).isEqualTo("https://example.com/new");
	}
}
