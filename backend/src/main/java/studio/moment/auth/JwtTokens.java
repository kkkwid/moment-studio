package studio.moment.auth;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Component;
import studio.moment.config.SecuritySettings;
import studio.moment.user.Account;

@Component
public class JwtTokens {
    private final JwtEncoder encoder;
    private final SecuritySettings settings;

    public JwtTokens(JwtEncoder encoder, SecuritySettings settings) {
        this.encoder = encoder;
        this.settings = settings;
    }

    String issue(Account account, UUID sessionId, Instant now, Instant sessionExpiration) {
        var expiry = now.plus(settings.accessExpiration());
        if (expiry.isAfter(sessionExpiration)) expiry = sessionExpiration;
        var claims = JwtClaimsSet.builder().issuer(settings.issuer()).audience(List.of(settings.audience()))
                .subject(account.id().toString()).issuedAt(now).expiresAt(expiry).id(UUID.randomUUID().toString())
                .claim("sid", sessionId.toString()).claim("roles", account.roles().stream().map(Enum::name).sorted().toList())
                .build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }
}
