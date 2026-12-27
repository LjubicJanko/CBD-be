package cbd.order_tracker.controller;

import cbd.order_tracker.model.FileKind;
import cbd.order_tracker.model.OrderExecutionStatus;
import cbd.order_tracker.model.OrderPriority;
import cbd.order_tracker.model.OrderStatus;
import cbd.order_tracker.model.dto.request.*;
import cbd.order_tracker.model.dto.response.*;
import cbd.order_tracker.model.dto.request.ChangeStatusRequestDto;
import cbd.order_tracker.model.dto.request.CombineExtensionsReqDto;
import cbd.order_tracker.model.dto.request.EditPrintFilesUrlDto;
import cbd.order_tracker.model.dto.request.EditShipmentInfoDto;
import cbd.order_tracker.model.dto.request.OrderRequestDto;
import cbd.order_tracker.model.dto.response.OrderExtensionDto;
import cbd.order_tracker.service.OrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

	private final OrderService orderService;

	@GetMapping("/get/{id}")
	public ResponseEntity<OrderDTO> getOrderById(@PathVariable Long id) {
		return new ResponseEntity<>(orderService.getOrderById(id), HttpStatus.OK);
	}

	@GetMapping("/{id}/files/{kind}")
	public ResponseEntity<byte[]> getCustomOrderFile(@PathVariable Long id, @PathVariable FileKind kind) {
		CustomOrderFileDto file = orderService.getCustomOrderFile(id, kind);
		return ResponseEntity.ok()
				.header(HttpHeaders.CONTENT_TYPE, file.contentType())
				.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file.fileName()).build().toString())
				.header("X-Content-Type-Options", "nosniff")
				.body(file.bytes());
	}

	@GetMapping("/get")
	public ResponseEntity<List<OrderDTO>> getAll(@RequestParam(required = false) List<OrderStatus> statuses) {
		return new ResponseEntity<>(orderService.getAll(statuses), HttpStatus.OK);
	}

	@GetMapping("/fetchPageable")
	public ResponseEntity<PageableResponse<OrderOverviewDto>> fetchPageable(
			@RequestParam(required = false) String searchTerm,
			@RequestParam(required = false) List<OrderStatus> statuses,
			@RequestParam(required = false) List<OrderPriority> priorities,
			@RequestParam(required = false) String sortCriteria,
			@RequestParam(required = false) String sort,
			@RequestParam(required = true) Integer page,
			@RequestParam(required = true) Integer perPage,
			@RequestParam(required = false) List<OrderExecutionStatus> executionStatuses,
			@RequestParam(defaultValue = "false") boolean deadlineOnly) {
		return ResponseEntity.ok(orderService.fetchPageable(searchTerm, statuses, priorities, sortCriteria, sort, executionStatuses, page, perPage, deadlineOnly));
	}

	@GetMapping("/deadlineCounts")
	public DeadlineCountsDto deadlineCounts() {
		return orderService.deadlineCounts();
	}

	@GetMapping("/payments/{id}")
	public List<PaymentDto> getPayments(@PathVariable Long id) {
		return orderService.getPayments(id);
	}

	@GetMapping("/history/{id}")
	public List<OrderStatusHistoryDTO> getHistory(@PathVariable Long id) {
		return orderService.getHistory(id);
	}

	@GetMapping("/search")
	public ResponseEntity<PageableResponse<OrderOverviewDto>> search(@RequestParam(required = false) String searchTerm, @RequestParam(required = true) Integer page, @RequestParam(required = true) Integer perPage) {
		return new ResponseEntity<PageableResponse<OrderOverviewDto>>(orderService.searchOrders(searchTerm, page, perPage), HttpStatus.OK);
	}

	@GetMapping("/track/{tenantSlug}/{trackingId}")
	public ResponseEntity<OrderTrackingDTO> trackOrder(@PathVariable String tenantSlug, @PathVariable String trackingId) {
		return ResponseEntity.ok(orderService.getOrderByTrackingId(tenantSlug, trackingId));
	}

	@PostMapping("/create")
	public OrderDTO createOrder(@Valid @RequestBody CreateOrderRequestDto order) {
		return orderService.createOrder(order);
	}

	@PutMapping("/{id}")
	public OrderDTO updateOrder(@PathVariable Long id, @Valid @RequestBody OrderRequestDto order) {
		return orderService.updateOrder(id, order);
	}

	@PutMapping("/changeExecutionStatus/{id}")
	public OrderDTO changeExecutionStatus(@PathVariable Long id, @Valid @RequestBody ChangeExecutionStatusRequestDto request) {
		return orderService.changeExecutionStatus(id, request.getExecutionStatus(), request.getNote(), request.getPlannedEndingDate());
	}

	@PutMapping("/pause/{id}")
	public OrderDTO pauseOrder(@PathVariable Long id, @Valid @RequestBody String pausingComment) {
		return orderService.pauseOrder(id, pausingComment);
	}

	@PutMapping("/reactivate/{id}")
	public OrderDTO reactivateOrder(@PathVariable Long id, @Valid @RequestBody ReactivateOrderRequestDto request) {
		return orderService.reactivateOrder(id, request.getPlannedEndingDate());
	}

	@PostMapping("/changeStatus/{id}")
	public OrderDTO changeStatus(@PathVariable Long id, @Valid @RequestBody ChangeStatusRequestDto body) {
		return orderService.changeStatus(id, body.getClosingComment(), body.getPostalCode(), body.getPostalService(), body.getPrintFilesUrl(),
				body.getExpectedStatus());
	}

	@PostMapping("/addPayment/{id}")
	public ResponseEntity<UpdatePaymentsResponse> addPayment(@PathVariable Long id, @Valid @RequestBody PaymentRequestDto payment) {
		return new ResponseEntity<>(orderService.addPayment(id, payment), HttpStatus.OK);
	}

	@PutMapping("/editPayment/{id}")
	public ResponseEntity<UpdatePaymentsResponse> editPayment(@PathVariable Long id, @Valid @RequestBody EditPaymentRequestDto payment) {
		return new ResponseEntity<>(orderService.editPayment(id, payment), HttpStatus.OK);
	}

	@PutMapping("/deletePayment/{id}")
	public ResponseEntity<UpdatePaymentsResponse> deletePayment(@PathVariable Long id, @RequestParam Long paymentId) {
		return new ResponseEntity<>(orderService.deletePayment(id, paymentId), HttpStatus.OK);
	}

	@PutMapping("/editContactInfo/{id}")
	public OrderDTO editContactInfo(@PathVariable Long id, @Valid @RequestBody EditContactInfoReqDto dto) {
		return orderService.editOrderContactInfo(id, dto);
	}

	@PutMapping("/editShipmentInfo/{id}")
	public ResponseEntity<OrderDTO> editShipmentInfo(@PathVariable Long id, @Valid @RequestBody EditShipmentInfoDto dto) {
		return new ResponseEntity<>(orderService.editShipmentInfo(id, dto), HttpStatus.OK);
	}

	@PreAuthorize("hasAnyRole('company_admin','SUPERADMIN')")
	@PutMapping("/editPrintFilesUrl/{id}")
	public ResponseEntity<OrderDTO> editPrintFilesUrl(@PathVariable Long id, @Valid @RequestBody EditPrintFilesUrlDto dto) {
		return new ResponseEntity<>(orderService.editPrintFilesUrl(id, dto), HttpStatus.OK);
	}

	@PostMapping("/combineExtensions")
	public ResponseEntity<OrderExtensionDto> combineExtensions(@Valid @RequestBody CombineExtensionsReqDto dto) {
		return new ResponseEntity<>(orderService.combineExtensions(dto), HttpStatus.OK);
	}

	@DeleteMapping("/delete/{id}")
	public void deleteOrder(@PathVariable Long id) {
		orderService.deleteOrder(id);
	}
}
