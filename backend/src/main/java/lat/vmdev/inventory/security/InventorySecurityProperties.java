package lat.vmdev.inventory.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "inventory.security")
public class InventorySecurityProperties {

    private boolean enabled;
    private String rolesClaim = "roles";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getRolesClaim() {
        return rolesClaim;
    }

    public void setRolesClaim(String rolesClaim) {
        if (rolesClaim == null || rolesClaim.trim().isEmpty()) {
            return;
        }
        this.rolesClaim = rolesClaim;
    }
}
