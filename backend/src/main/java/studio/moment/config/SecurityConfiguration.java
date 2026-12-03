package studio.moment.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.cors.*;
import studio.moment.auth.AccountAuthentication;
import studio.moment.common.ApiError;

@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {
    private static final String AUTH = "/api/v1/auth";
    private static final String CHANGE_PASSWORD = "/api/v1/users/me/password";

    private SecretKeySpec signingKey(SecuritySettings settings) {
        return new SecretKeySpec(Base64.getDecoder().decode(settings.jwtSecret()), "HmacSHA256");
    }

    @Bean
    JwtEncoder jwtEncoder(SecuritySettings settings) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(signingKey(settings)));
    }

    @Bean
    JwtDecoder jwtDecoder(SecuritySettings settings) {
        var decoder = NimbusJwtDecoder.withSecretKey(signingKey(settings)).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                new JwtTimestampValidator(Duration.ZERO), new JwtIssuerValidator(settings.issuer()),
                jwt -> jwt.getExpiresAt() != null && jwt.getAudience() != null && jwt.getAudience().contains(settings.audience())
                        ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"))));
        return decoder;
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    UrlBasedCorsConfigurationSource corsConfigurationSource(SecuritySettings settings) {
        var cors = new CorsConfiguration();
        cors.setAllowedOrigins(settings.allowedOrigins());
        cors.setAllowedMethods(List.of("GET", "POST", "PATCH", "PUT", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-CSRF-TOKEN"));
        cors.setAllowCredentials(true);
        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/v1/**", cors);
        return source;
    }

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, AccountAuthentication accounts, SecuritySettings settings,
                                    ObjectMapper json, UrlBasedCorsConfigurationSource cors) throws Exception {
        var csrf = new CookieCsrfTokenRepository();
        csrf.setHeaderName("X-CSRF-TOKEN");
        csrf.setCookieCustomizer(cookie -> cookie.httpOnly(true).path(AUTH)
                .secure(settings.cookieSecure()).sameSite(settings.cookieSameSite()));

        var csrfHandler = new CsrfTokenRequestAttributeHandler() {
            @Override
            public String resolveCsrfTokenValue(jakarta.servlet.http.HttpServletRequest request,
                                                org.springframework.security.web.csrf.CsrfToken token) {
                return request.getHeader(token.getHeaderName());
            }
        };
        var paths = PathPatternRequestMatcher.withDefaults();
        return http
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(cache -> cache.disable())
                .cors(config -> config.configurationSource(cors))
                .csrf(config -> config.csrfTokenRepository(csrf).csrfTokenRequestHandler(csrfHandler)
                        .requireCsrfProtectionMatcher(paths.matcher(HttpMethod.POST, AUTH + "/**")))
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'none'; frame-ancestors 'none'"))
                        .referrerPolicy(referrer -> referrer.policy(
                                org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER)))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, error) -> write(response, json, ApiError.unauthorized()))
                        .accessDeniedHandler((request, response, error) -> write(response, json,
                                error instanceof org.springframework.security.web.csrf.CsrfException
                                  ? new ApiError(403, "CSRF_INVALID", "보안 확인에 실패했습니다. 다시 시도해 주세요.")
                                  : ApiError.forbidden())))
                .authorizeHttpRequests(rules -> rules
                        .requestMatchers(HttpMethod.GET, "/actuator/health", "/api/v1/service-status", AUTH + "/csrf", AUTH + "/availability").permitAll()
                        .requestMatchers(HttpMethod.POST, AUTH + "/signup", AUTH + "/login", AUTH + "/refresh", AUTH + "/logout").permitAll()
                        .requestMatchers(HttpMethod.GET, AUTH + "/me").authenticated()
                        .requestMatchers(HttpMethod.PATCH, CHANGE_PASSWORD).authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/v1/videos/*/preview", "/api/v1/videos/*/download").permitAll()
                        .requestMatchers(HttpMethod.HEAD, "/api/v1/videos/*/preview", "/api/v1/videos/*/download").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/shorts/projects/*/archive/*").permitAll()
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/users/**", "/api/v1/projects/**", "/api/v1/jobs/**", "/api/v1/videos/**").hasRole("USER")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth -> oauth
                        .authenticationEntryPoint((request, response, error) -> write(response, json, ApiError.unauthorized()))
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(accounts::authenticate)))
                .build();
    }

    private static void write(HttpServletResponse response, ObjectMapper json, ApiError error) throws IOException {
        response.setStatus(error.status());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        json.writeValue(response.getOutputStream(), error.body());
    }
}
