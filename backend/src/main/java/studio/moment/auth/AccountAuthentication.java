package studio.moment.auth;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import studio.moment.user.AccountRepository;
import studio.moment.user.AccountStatus;

@Service
public class AccountAuthentication {
    private final AccountRepository accounts;
    private final SessionStore sessions;

    public AccountAuthentication(AccountRepository accounts, SessionStore sessions) {
        this.accounts = accounts;
        this.sessions = sessions;
    }

    @Transactional(readOnly = true)
    public AbstractAuthenticationToken authenticate(Jwt jwt) {
        UUID id;
        UUID session;
        List<String> claimedRoles;
        try {
            id = UUID.fromString(jwt.getSubject());
            session = UUID.fromString(jwt.getClaimAsString("sid"));
            claimedRoles = jwt.getClaimAsStringList("roles");
            if (jwt.getId() == null || jwt.getIssuedAt() == null || claimedRoles == null) throw invalid();
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw invalid();
        }
        var account = accounts.findById(id).orElseThrow(AccountAuthentication::invalid);
        var roles = account.roles().stream().map(Enum::name).toList();
        if (account.status() != AccountStatus.APPROVED || !new HashSet<>(claimedRoles).equals(new HashSet<>(roles))
                || !sessions.isActive(id, session, Instant.now())) {
            throw invalid();
        }
        List<GrantedAuthority> authorities = account.passwordChangeRequired()
                ? List.of(new SimpleGrantedAuthority("ROLE_PASSWORD_CHANGE"))
                : roles.stream().map(role -> (GrantedAuthority) new SimpleGrantedAuthority(role)).toList();
        return new JwtAuthenticationToken(jwt, authorities, id.toString());
    }

    private static InvalidBearerTokenException invalid() {
        return new InvalidBearerTokenException("Invalid session");
    }
}
