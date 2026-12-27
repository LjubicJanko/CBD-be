package cbd.order_tracker.service.impl;

import cbd.order_tracker.config.FeatureGuard;
import cbd.order_tracker.exceptions.OrderNotEditableException;
import cbd.order_tracker.exceptions.OrderNotFoundException;
import cbd.order_tracker.exceptions.TenantNotFoundException;
import cbd.order_tracker.exceptions.TooManyCustomerOrdersException;
import cbd.order_tracker.model.CustomOrder;
import cbd.order_tracker.model.CustomOrderDesign;
import cbd.order_tracker.model.CustomOrderFile;
import cbd.order_tracker.model.CustomOrderLine;
import cbd.order_tracker.model.DesignType;
import cbd.order_tracker.model.DesignVariant;
import cbd.order_tracker.model.FileKind;
import cbd.order_tracker.model.KitRole;
import cbd.order_tracker.model.OrderRecord;
import cbd.order_tracker.model.OrderStatus;
import cbd.order_tracker.model.Sport;
import cbd.order_tracker.model.Tenant;
import cbd.order_tracker.model.dto.request.CustomDesignEditReqDto;
import cbd.order_tracker.model.dto.request.CustomDesignReqDto;
import cbd.order_tracker.model.dto.request.CustomLineReqDto;
import cbd.order_tracker.model.dto.request.CustomOrderEditReqDto;
import cbd.order_tracker.model.dto.request.CustomOrderReqDto;
import cbd.order_tracker.model.dto.response.CustomOrderCreatedDto;
import cbd.order_tracker.model.dto.response.OrderTrackingDTO;
import cbd.order_tracker.model.enums.Feature;
import cbd.order_tracker.repository.CustomOrderFileRepository;
import cbd.order_tracker.repository.CustomOrderRepository;
import cbd.order_tracker.repository.OrderRepository;
import cbd.order_tracker.repository.TenantRepository;
import cbd.order_tracker.service.CustomOrderService;
import cbd.order_tracker.service.NotificationService;
import cbd.order_tracker.service.OrderService;
import cbd.order_tracker.util.ContactInfoValidator;
import cbd.order_tracker.util.UploadedImageType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CustomOrderServiceImpl implements CustomOrderService {

	static final int DAILY_LIMIT = 30;

	private final TenantRepository tenantRepository;
	private final OrderRepository orderRepository;
	private final CustomOrderRepository customOrderRepository;
	private final CustomOrderFileRepository fileRepository;
	private final FeatureGuard featureGuard;
	private final NotificationService notificationService;
	private final OrderService orderService;

	private record DesignSlot(DesignVariant variant, KitRole kitRole) {
	}

	@Transactional
	@Override
	public CustomOrderCreatedDto create(String tenantSlug, CustomOrderReqDto dto, MultipartFile logo,
			MultipartFile reference) {
		Tenant tenant = findActiveTenantBySlug(tenantSlug);
		featureGuard.requireFeature(tenant, Feature.CUSTOM_ORDER.getKey());
		featureGuard.requireFeature(tenant, Feature.ORDERS.getKey());
		ContactInfoValidator.validate(dto.getContactInfo());
		validateDesignSet(dto);
		validateDesignType(dto, reference);
		dto.getDesigns().forEach(CustomOrderServiceImpl::validateLines);
		CustomOrderFile logoFile = toFile(FileKind.LOGO, logo);
		CustomOrderFile referenceFile = toFile(FileKind.REFERENCE, reference);
		if (orderRepository.countCustomerOrdersIncludingDeleted(tenant.getId(),
				LocalDateTime.now().minusHours(24)) >= DAILY_LIMIT) {
			throw new TooManyCustomerOrdersException("Too many orders were received today, please try again later");
		}

		CustomOrder customOrder = toCustomOrder(dto);
		OrderRecord order = OrderRecord.customerOrder(dto.getName(), describe(customOrder), dto.getContactInfo());
		order.setTenant(tenant);
		order = orderRepository.save(order);
		customOrder.setOrder(order);
		customOrderRepository.save(customOrder);
		storeFile(order, logoFile);
		storeFile(order, referenceFile);
		Long historyId = order.getStatusHistory().stream()
				.filter(history -> history.getStatus() == OrderStatus.PENDING)
				.findFirst()
				.orElseThrow()
				.getId();
		notificationService.notifyCustomerOrderRequested(order, historyId);
		return new CustomOrderCreatedDto(order.getTrackingId());
	}

	@Transactional(isolation = Isolation.READ_COMMITTED)
	@Override
	public OrderTrackingDTO edit(String tenantSlug, String trackingId, CustomOrderEditReqDto dto) {
		Tenant tenant = findActiveTenantBySlug(tenantSlug);
		featureGuard.requireFeature(tenant, Feature.CUSTOM_ORDER.getKey());
		OrderRecord order = orderRepository.findIdByTrackingId(trackingId, tenant.getId())
				.flatMap(orderRepository::findByIdForUpdate)
				.filter(OrderRecord::isCustomerOrder)
				.orElseThrow(() -> new OrderNotFoundException("Order not found"));
		if (!order.editableAsCustomerOrder()) {
			throw new OrderNotEditableException("This order can no longer be edited");
		}
		CustomOrder customOrder = customOrderRepository.findByOrderId(order.getId())
				.orElseThrow(() -> new OrderNotFoundException("Order not found"));
		ContactInfoValidator.validate(dto.getContactInfo());
		validateBrief(customOrder.getDesignType(), dto.getDesignBrief());
		dto.getDesigns().forEach(CustomOrderServiceImpl::validateLines);
		replaceLines(customOrder, dto.getDesigns());

		customOrder.setDesignBrief(customOrder.getDesignType() == DesignType.CUSTOM ? dto.getDesignBrief() : null);
		customOrder.setPrintTeamName(dto.isPrintTeamName());
		order.setName(dto.getName());
		order.setDescription(describe(customOrder));
		order.setContactInfo(dto.getContactInfo());
		return orderService.getOrderByTrackingId(tenantSlug, trackingId);
	}

	private Tenant findActiveTenantBySlug(String tenantSlug) {
		return tenantRepository.findBySlug(tenantSlug.toLowerCase())
				.filter(Tenant::isActive)
				.orElseThrow(() -> new TenantNotFoundException("Tenant not found"));
	}

	private static DesignSlot slotOf(CustomDesignEditReqDto design) {
		return new DesignSlot(design.getVariant(), design.getKitRole());
	}

	private static Map<DesignSlot, CustomDesignEditReqDto> bySlot(List<? extends CustomDesignEditReqDto> designs) {
		Map<DesignSlot, CustomDesignEditReqDto> slots = designs.stream()
				.collect(Collectors.toMap(CustomOrderServiceImpl::slotOf, Function.identity(), (first, second) -> first));
		if (slots.size() != designs.size()) {
			throw new IllegalArgumentException("Only one design per variant and kit role is allowed");
		}
		return slots;
	}

	private static void validateDesignSet(CustomOrderReqDto dto) {
		bySlot(dto.getDesigns());
		if (dto.getDesigns().stream().noneMatch(design -> design.getVariant() == DesignVariant.HOME)) {
			throw new IllegalArgumentException("A home design is required");
		}
		if (dto.getSport() == Sport.BASKETBALL
				&& dto.getDesigns().stream().anyMatch(design -> design.getKitRole() == KitRole.GOALKEEPER)) {
			throw new IllegalArgumentException("Basketball has no goalkeeper design");
		}
	}

	private static void validateBrief(DesignType designType, String designBrief) {
		boolean present = designBrief != null && !designBrief.isBlank();
		if (designType == DesignType.CUSTOM && !present) {
			throw new IllegalArgumentException("A design brief is required for a custom design");
		}
		if (designType == DesignType.TEMPLATE && present) {
			throw new IllegalArgumentException("A template order cannot have a design brief");
		}
	}

	private static void validateDesignType(CustomOrderReqDto dto, MultipartFile reference) {
		validateBrief(dto.getDesignType(), dto.getDesignBrief());
		if (dto.getDesignType() == DesignType.TEMPLATE) {
			if (reference != null) {
				throw new IllegalArgumentException("A template order cannot have a reference image");
			}
			if (dto.getDesigns().stream().anyMatch(design -> design.getTemplateKey() == null
					|| design.getTemplateName() == null || design.getTemplateName().isBlank())) {
				throw new IllegalArgumentException("Each template design needs templateKey and templateName");
			}
		} else if (dto.getDesigns().stream()
				.anyMatch(design -> design.getTemplateKey() != null || design.getTemplateName() != null)) {
			throw new IllegalArgumentException("A custom design cannot use a template");
		}
	}

	private static void validateLines(CustomDesignEditReqDto design) {
		if (design.getLines().stream()
				.anyMatch(line -> (trimToNull(line.getPlayerName()) != null || line.getNumber() != null)
						&& line.getQuantity() != 1)) {
			throw new IllegalArgumentException("A line with a name or number must have quantity 1");
		}
	}

	private static String trimToNull(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}

	private static CustomOrder toCustomOrder(CustomOrderReqDto dto) {
		CustomOrder customOrder = new CustomOrder();
		customOrder.setSport(dto.getSport());
		customOrder.setItemType(dto.getItemType());
		customOrder.setDesignType(dto.getDesignType());
		customOrder.setDesignBrief(dto.getDesignType() == DesignType.CUSTOM ? dto.getDesignBrief() : null);
		customOrder.setPrintTeamName(dto.isPrintTeamName());
		for (CustomDesignReqDto source : dto.getDesigns()) {
			CustomOrderDesign design = new CustomOrderDesign();
			design.setCustomOrder(customOrder);
			design.setVariant(source.getVariant());
			design.setKitRole(source.getKitRole());
			design.setTemplateKey(source.getTemplateKey());
			design.setTemplateName(source.getTemplateName());
			addLines(design, source.getLines());
			customOrder.getDesigns().add(design);
		}
		return customOrder;
	}

	private static void replaceLines(CustomOrder customOrder, List<CustomDesignEditReqDto> edits) {
		Map<DesignSlot, CustomDesignEditReqDto> slots = bySlot(edits);
		if (slots.size() != customOrder.getDesigns().size() || !customOrder.getDesigns().stream()
				.allMatch(design -> slots.containsKey(new DesignSlot(design.getVariant(), design.getKitRole())))) {
			throw new IllegalArgumentException("Designs cannot be added or removed");
		}
		for (CustomOrderDesign design : customOrder.getDesigns()) {
			design.getLines().clear();
			addLines(design, slots.get(new DesignSlot(design.getVariant(), design.getKitRole())).getLines());
		}
	}

	private static void addLines(CustomOrderDesign design, List<CustomLineReqDto> lines) {
		for (CustomLineReqDto source : lines) {
			CustomOrderLine line = new CustomOrderLine();
			line.setDesign(design);
			line.setSize(source.getSize());
			line.setQuantity(source.getQuantity());
			line.setPlayerName(trimToNull(source.getPlayerName()));
			line.setNumber(source.getNumber());
			design.getLines().add(line);
		}
	}

	private static String describe(CustomOrder customOrder) {
		int pieces = customOrder.getDesigns().stream()
				.flatMap(design -> design.getLines().stream())
				.mapToInt(CustomOrderLine::getQuantity)
				.sum();
		return "%s %s, %s design, %d %s".formatted(
				label(customOrder.getSport()),
				label(customOrder.getItemType()).toLowerCase(Locale.ROOT),
				label(customOrder.getDesignType()).toLowerCase(Locale.ROOT),
				pieces,
				pieces == 1 ? "piece" : "pieces");
	}

	private static String label(Enum<?> value) {
		String words = value.name().replace('_', ' ').toLowerCase(Locale.ROOT);
		return Character.toUpperCase(words.charAt(0)) + words.substring(1);
	}

	private static CustomOrderFile toFile(FileKind kind, MultipartFile upload) {
		if (upload == null) {
			return null;
		}
		byte[] bytes;
		try {
			bytes = upload.getBytes();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		UploadedImageType type = UploadedImageType.detect(bytes)
				.orElseThrow(() -> new IllegalArgumentException("Only PNG, JPEG or WEBP images are accepted"));
		CustomOrderFile file = new CustomOrderFile();
		file.setKind(kind);
		file.setContentType(type.getContentType());
		file.setSizeBytes(bytes.length);
		file.setBytes(bytes);
		return file;
	}

	private void storeFile(OrderRecord order, CustomOrderFile file) {
		if (file != null) {
			file.setOrderId(order.getId());
			fileRepository.save(file);
		}
	}
}
