package cbd.order_tracker.controller;

import cbd.order_tracker.model.dto.request.NotificationPreferenceReqDto;
import cbd.order_tracker.model.dto.request.NotificationReadReqDto;
import cbd.order_tracker.model.dto.response.NotificationDto;
import cbd.order_tracker.model.dto.response.NotificationPreferenceDto;
import cbd.order_tracker.model.dto.response.PageableResponse;
import cbd.order_tracker.model.dto.response.UnreadCountDto;
import cbd.order_tracker.service.NotificationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** The current user's in-app order change notifications. Not feature-gated. */
@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

	private final NotificationService notificationService;

	@GetMapping
	public ResponseEntity<PageableResponse<NotificationDto>> list(
			@RequestParam(defaultValue = "0") Integer page,
			@RequestParam(defaultValue = "20") Integer perPage,
			@RequestParam(defaultValue = "false") boolean unreadOnly) {
		return ResponseEntity.ok(notificationService.list(page, perPage, unreadOnly));
	}

	@GetMapping("/unread-count")
	public ResponseEntity<UnreadCountDto> unreadCount() {
		return ResponseEntity.ok(notificationService.unreadCount());
	}

	@PatchMapping("/{id}/read")
	public ResponseEntity<Void> setRead(@PathVariable Long id, @Valid @RequestBody NotificationReadReqDto body) {
		notificationService.setRead(id, body.getRead());
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/read-all")
	public ResponseEntity<Void> markAllRead() {
		notificationService.markAllRead();
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/{id}")
	public ResponseEntity<Void> delete(@PathVariable Long id) {
		notificationService.delete(id);
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping
	public ResponseEntity<Void> deleteAll(@RequestParam(defaultValue = "true") boolean readOnly) {
		notificationService.deleteAll(readOnly);
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/preferences")
	public ResponseEntity<List<NotificationPreferenceDto>> getPreferences() {
		return ResponseEntity.ok(notificationService.getPreferences());
	}

	@PutMapping("/preferences")
	public ResponseEntity<List<NotificationPreferenceDto>> updatePreferences(
			@Valid @RequestBody List<@Valid NotificationPreferenceReqDto> preferences) {
		return ResponseEntity.ok(notificationService.updatePreferences(preferences));
	}
}
