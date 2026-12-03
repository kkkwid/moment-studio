package studio.moment.user;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record AccountView(UUID id, String loginId, String name, String email, AccountStatus status,
                          Set<Role> roles, boolean passwordChangeRequired, Instant createdAt,
                          Instant approvedAt, Instant lastLoginAt) {}
