package cbd.order_tracker.model.dto.response;

import java.time.LocalDateTime;
import java.util.Set;

public class UserDto {
	private Integer id;
	private String fullName;
	private String username;
	private LocalDateTime createdAt;
	private Set<RoleDto> roles;
	private boolean superadmin;

	public Integer getId() { return id; }
	public void setId(Integer id) { this.id = id; }
	public String getFullName() { return fullName; }
	public void setFullName(String fullName) { this.fullName = fullName; }
	public String getUsername() { return username; }
	public void setUsername(String username) { this.username = username; }
	public LocalDateTime getCreatedAt() { return createdAt; }
	public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
	public Set<RoleDto> getRoles() { return roles; }
	public void setRoles(Set<RoleDto> roles) { this.roles = roles; }
	public boolean isSuperadmin() { return superadmin; }
	public void setSuperadmin(boolean superadmin) { this.superadmin = superadmin; }
}