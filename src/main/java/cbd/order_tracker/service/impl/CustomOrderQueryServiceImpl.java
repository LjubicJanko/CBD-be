package cbd.order_tracker.service.impl;

import cbd.order_tracker.exceptions.ResourceNotFound;
import cbd.order_tracker.model.CustomOrderFile;
import cbd.order_tracker.model.FileKind;
import cbd.order_tracker.model.dto.response.CustomOrderDto;
import cbd.order_tracker.model.dto.response.CustomOrderFileDto;
import cbd.order_tracker.repository.CustomOrderFileRepository;
import cbd.order_tracker.repository.CustomOrderFileRepository.StoredKind;
import cbd.order_tracker.repository.CustomOrderRepository;
import cbd.order_tracker.service.CustomOrderQueryService;
import cbd.order_tracker.util.CustomOrderMapper;
import cbd.order_tracker.util.UploadedImageType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CustomOrderQueryServiceImpl implements CustomOrderQueryService {

	private final CustomOrderRepository customOrderRepository;
	private final CustomOrderFileRepository fileRepository;

	@Transactional(readOnly = true)
	@Override
	public Map<Long, CustomOrderDto> findByOrderIds(Collection<Long> orderIds) {
		if (orderIds.isEmpty()) {
			return Map.of();
		}
		Map<Long, Set<FileKind>> files = fileRepository.findKinds(orderIds).stream()
				.collect(Collectors.groupingBy(StoredKind::getOrderId,
						Collectors.mapping(StoredKind::getKind, Collectors.toSet())));
		return customOrderRepository.findByOrderIdIn(orderIds).stream()
				.collect(Collectors.toMap(customOrder -> customOrder.getOrder().getId(),
						customOrder -> CustomOrderMapper.toDto(customOrder,
								files.getOrDefault(customOrder.getOrder().getId(), Set.of()))));
	}

	@Transactional(readOnly = true)
	@Override
	public CustomOrderFileDto findFile(Long orderId, FileKind kind) {
		CustomOrderFile file = fileRepository.findByOrderIdAndKind(orderId, kind)
				.orElseThrow(() -> new ResourceNotFound("File not found"));
		String extension = UploadedImageType.ofContentType(file.getContentType())
				.map(UploadedImageType::getExtension)
				.orElseThrow(() -> new ResourceNotFound("File not found"));
		String fileName = kind.name().toLowerCase() + "-" + orderId + "." + extension;
		return new CustomOrderFileDto(file.getBytes(), file.getContentType(), fileName);
	}
}
