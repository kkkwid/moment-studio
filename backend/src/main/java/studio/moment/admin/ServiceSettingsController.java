package studio.moment.admin;

import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class ServiceSettingsController {
    private final ServiceSettings settings;

    ServiceSettingsController(ServiceSettings settings) {
        this.settings = settings;
    }

    @GetMapping("/service-status")
    ServiceSettings.Availability availability() {
        return settings.availability();
    }

    @GetMapping("/admin/service-settings")
    ServiceSettings.View view() {
        return settings.view();
    }

    @PutMapping("/admin/service-settings")
    ServiceSettings.View update(@AuthenticationPrincipal Jwt token, @Valid @RequestBody ServiceSettings.Settings input) {
        return settings.update(AdminAccess.Actor.from(token), input);
    }
}
