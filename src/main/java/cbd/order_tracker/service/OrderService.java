package cbd.order_tracker.service;

import cbd.order_tracker.model.*;
import cbd.order_tracker.model.dto.request.*;
import cbd.order_tracker.model.dto.response.*;
import cbd.order_tracker.model.dto.request.CombineExtensionsReqDto;
import cbd.order_tracker.model.dto.request.EditPrintFilesUrlDto;
import cbd.order_tracker.model.dto.request.EditShipmentInfoDto;
import cbd.order_tracker.model.dto.request.OrderExtensionReqDto;
import cbd.order_tracker.model.dto.request.OrderRequestDto;
import cbd.order_tracker.model.dto.response.OrderExtensionDto;

import java.time.LocalDate;
import java.util.List;

public interface OrderService {

    OrderDTO createOrder(OrderRequestDto order);

    OrderExtensionDto createExtension(String tenantSlug, OrderExtensionReqDto order);

    OrderDTO updateOrder(Long id, OrderRequestDto order);

    OrderDTO changeExecutionStatus(Long id, OrderExecutionStatus executionStatus, String note, LocalDate plannedEndingDate);

    OrderDTO pauseOrder(Long id, String pausingComment);

    OrderDTO reactivateOrder(Long id, LocalDate plannedEndingDate);

    OrderDTO changeStatus(Long id, String closingComment, String postalCode, String postalService, String printFilesUrl,
            OrderStatus expectedStatus);

    UpdatePaymentsResponse addPayment(Long id, PaymentRequestDto payment);

    UpdatePaymentsResponse editPayment(Long orderId, EditPaymentRequestDto updatedPayment);

    UpdatePaymentsResponse deletePayment(Long orderId, Long paymentId);

    OrderDTO getOrderById(Long id);

    PageableResponse<OrderOverviewDto> fetchPageable(
            String searchTerm,
            List<OrderStatus> statuses,
            List<OrderPriority> priorities,
            String sortCriteria,
            String sort,
            List<OrderExecutionStatus> executionStatuses,
            Integer page,
            Integer perPage,
            boolean deadlineOnly
    );

    DeadlineCountsDto deadlineCounts();

    List<OrderDTO> getAll(List<OrderStatus> statuses);

    OrderTrackingDTO getOrderByTrackingId(String tenantSlug, String trackingId);

    CustomOrderFileDto getCustomOrderFile(Long id, FileKind kind);

    void deleteOrder(Long id);

    PageableResponse<OrderOverviewDto> searchOrders(String searchTerm, Integer page, Integer perPage);

    List<PaymentDto> getPayments(Long orderId);

    List<OrderStatusHistoryDTO> getHistory(Long orderId);

    OrderExtensionDto editContactInfo(String tenantSlug, String trackingId, ContactInfo contactInfo);

    OrderExtensionDto editExtension(String tenantSlug, String trackingId, OrderExtensionReqDto dto);

    OrderDTO editOrderContactInfo(Long id, EditContactInfoReqDto dto);

    OrderDTO editShipmentInfo(Long id, EditShipmentInfoDto dto);

    OrderDTO editPrintFilesUrl(Long id, EditPrintFilesUrlDto dto);

    OrderExtensionDto combineExtensions(CombineExtensionsReqDto dto);
}
