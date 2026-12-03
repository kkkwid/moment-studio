package studio.moment.admin;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("moment.bootstrap")
record BootstrapSettings(boolean enabled, String loginId, String password, String email) {
    @Override
    public String toString() {
        return "BootstrapSettings[enabled=" + enabled + "]";
    }
}
