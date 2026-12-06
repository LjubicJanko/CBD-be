package cbd.order_tracker.model.dto.request;

import jakarta.validation.constraints.NotBlank;


public class ChangePasswordDto {

	@NotBlank
	private String username;
	@NotBlank
	private String oldPassword;
	@NotBlank
	private String newPassword;

	// Getters and setters
	public String getUsername() {
		return username;
	}

	public void setUsername(String username) {
		this.username = username;
	}

	public String getOldPassword() {
		return oldPassword;
	}

	public void setOldPassword(String oldPassword) {
		this.oldPassword = oldPassword;
	}

	public String getNewPassword() {
		return newPassword;
	}

	public void setNewPassword(String newPassword) {
		this.newPassword = newPassword;
	}
}
