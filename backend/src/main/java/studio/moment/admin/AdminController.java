package studio.moment.admin;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import studio.moment.user.*;

@RestController
@RequestMapping("/api/v1/admin")
class AdminController {
    record StatusChange(@NotNull AccountStatus status, @Size(max = 500) String reason) {}
    record RoleChange(@NotEmpty Set<@NotNull Role> roles) {}

    private final AdminService admin;

    AdminController(AdminService admin) {
        this.admin = admin;
    }

    @GetMapping("/dashboard")
    Map<String, Long> dashboard() {
        return admin.dashboard();
    }

    @GetMapping("/users")
    AdminService.Members members(@RequestParam(defaultValue = "") String search,
                                 @RequestParam(required = false) AccountStatus status,
                                 @RequestParam(required = false) Role role,
                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate through,
                                 @RequestParam(defaultValue = "0") int page,
                                 @RequestParam(defaultValue = "20") int size) {
        return admin.members(search, status, role, from, through, page, size);
    }

    @GetMapping("/users/{id}")
    AccountView member(@PathVariable UUID id) {
        return admin.member(id);
    }

    @PatchMapping("/users/{id}/status")
    AccountView status(@PathVariable UUID id, @AuthenticationPrincipal Jwt token, @Valid @RequestBody StatusChange input) {
        return admin.updateStatus(actor(token), id, input.status(), input.reason());
    }

    @PutMapping("/users/{id}/roles")
    AccountView roles(@PathVariable UUID id, @AuthenticationPrincipal Jwt token, @Valid @RequestBody RoleChange input) {
        return admin.updateRoles(actor(token), id, input.roles());
    }

    @GetMapping("/users/{id}/approval-logs")
    List<AdminService.Approval> logs(@PathVariable UUID id) {
        return admin.approvalLogs(id);
    }

    private AdminService.Actor actor(Jwt token) {
        return new AdminService.Actor(UUID.fromString(token.getSubject()), UUID.fromString(token.getClaimAsString("sid")));
    }
}
