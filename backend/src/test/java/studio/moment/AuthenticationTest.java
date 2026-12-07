package studio.moment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;

@ActiveProfiles("test")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AuthenticationTest {
    private static final String BOOTSTRAP = UUID.randomUUID().toString();
    private static final String ADMIN_PASSWORD = UUID.randomUUID().toString();
    private static final String USER_PASSWORD = UUID.randomUUID().toString();
    private static final String LOGIN = "/auth/login";
    @org.junit.jupiter.api.io.TempDir static java.nio.file.Path TEST_STORAGE;

    private static final java.util.concurrent.atomic.AtomicReference<String> AI_RESPONSE = new java.util.concurrent.atomic.AtomicReference<>();
    private static final java.util.concurrent.atomic.AtomicReference<String> AI_REQUEST = new java.util.concurrent.atomic.AtomicReference<>();
    private static final java.util.concurrent.atomic.AtomicReference<String> MODERATION_REQUEST = new java.util.concurrent.atomic.AtomicReference<>();
    private static final java.util.concurrent.atomic.AtomicReference<String> VEO_REQUEST = new java.util.concurrent.atomic.AtomicReference<>();
    private static final java.util.concurrent.atomic.AtomicBoolean VEO_DONE = new java.util.concurrent.atomic.AtomicBoolean();
    private static final java.util.concurrent.atomic.AtomicReference<byte[]> VEO_VIDEO = new java.util.concurrent.atomic.AtomicReference<>();
    private static final java.util.concurrent.CopyOnWriteArrayList<String> VEO_SUBMISSIONS = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static final java.util.concurrent.atomic.AtomicInteger VEO_FAILURE_AT = new java.util.concurrent.atomic.AtomicInteger();
    private static com.sun.net.httpserver.HttpServer aiServer;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws IOException {
        aiServer = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        aiServer.createContext("/responses", exchange -> {
            try (exchange) {
                AI_REQUEST.set(new String(exchange.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                var response = AI_RESPONSE.get();
                if (response == null) {
                    exchange.sendResponseHeaders(500, -1);
                    return;
                }
                byte[] data = response.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, data.length);
                exchange.getResponseBody().write(data);
            }
        });
        aiServer.createContext("/moderations", exchange -> {
            try (exchange) {
                var request = new ObjectMapper().readTree(exchange.getRequestBody());
                MODERATION_REQUEST.set(request.toString());
                String name = request.path("input").path(0).path("text").asText();
                if (name.equals("review-unavailable.png")) {
                    exchange.sendResponseHeaders(503, -1);
                    return;
                }
                var categories = Map.of("sexual", name.equals("review-block.png"), "sexual/minors", false,
                        "illicit", name.equals("review-block.mp4"), "illicit/violent", false, "violence/graphic", false);
                byte[] response = new ObjectMapper().writeValueAsBytes(Map.of("results", List.of(Map.of("categories", categories))));
                exchange.sendResponseHeaders(200, response.length);
                exchange.getResponseBody().write(response);
            }
        });
        aiServer.createContext("/v1beta/models/", exchange -> {
            try (exchange) {
                if (exchange.getRequestMethod().equals("POST")) {
                    var submitted = new String(exchange.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                    VEO_REQUEST.set(submitted);
                    VEO_SUBMISSIONS.add(submitted);
                    if (VEO_SUBMISSIONS.size() == VEO_FAILURE_AT.get()) {
                        exchange.sendResponseHeaders(503, -1);
                        return;
                    }
                    byte[] result = "{\"name\":\"models/veo-3.1-fast-generate-preview/operations/test-op\"}".getBytes();
                    exchange.sendResponseHeaders(200, result.length);
                    exchange.getResponseBody().write(result);
                } else {
                    String url = "http://127.0.0.1:" + aiServer.getAddress().getPort() + "/v1beta/files/fixture:download";
                    var payload = VEO_DONE.get() ? Map.of("done", true, "response", Map.of("generateVideoResponse",
                            Map.of("generatedSamples", List.of(Map.of("video", Map.of("uri", url)))))) : Map.of("done", false);
                    byte[] result = new ObjectMapper().writeValueAsBytes(payload);
                    exchange.sendResponseHeaders(200, result.length);
                    exchange.getResponseBody().write(result);
                }
            }
        });
        aiServer.createContext("/v1beta/files/fixture:download", exchange -> {
            try (exchange) {
                byte[] video = VEO_VIDEO.get();
                exchange.sendResponseHeaders(200, video.length);
                exchange.getResponseBody().write(video);
            }
        });
        aiServer.start();
        registry.add("moment.ai.key", () -> UUID.randomUUID().toString());
        registry.add("moment.ai.request-reserve-krw", () -> "100");
        registry.add("moment.prompt-video.key", () -> UUID.randomUUID().toString());
        registry.add("moment.prompt-video.encryption-key", () -> UUID.randomUUID().toString());
        registry.add("moment.prompt-video.reserve-krw", () -> "777");
        registry.add("moment.prompt-video.poll-ms", () -> "500");
        registry.add("moment.prompt-video.origin", () -> "http://127.0.0.1:" + aiServer.getAddress().getPort());
        registry.add("moment.moderation.enabled", () -> true);
        registry.add("moment.moderation.key", () -> UUID.randomUUID().toString());
        registry.add("moment.moderation.endpoint", () -> "http://127.0.0.1:" + aiServer.getAddress().getPort() + "/moderations");
        registry.add("moment.ai.endpoint", () -> "http://127.0.0.1:" + aiServer.getAddress().getPort() + "/responses");
        var database = new PostgreSQLContainer<>("postgres:17-alpine");
        database.start();
        registry.add("spring.datasource.url", database::getJdbcUrl);
        registry.add("spring.datasource.username", database::getUsername);
        registry.add("spring.datasource.password", database::getPassword);
        registry.add("moment.video.storage", () -> TEST_STORAGE);
        registry.add("moment.security.jwt-secret", () -> Base64.getEncoder().encodeToString(UUID.randomUUID().toString().getBytes()));
        registry.add("moment.security.login-rate-limit", () -> "200");
        registry.add("moment.security.signup-rate-limit", () -> "100");
        registry.add("moment.bootstrap.enabled", () -> "true");
        registry.add("moment.bootstrap.login-id", () -> "phase1-admin");
        registry.add("moment.bootstrap.password", () -> BOOTSTRAP);
        registry.add("moment.bootstrap.email", () -> "phase1-admin@example.test");
    }

    @LocalServerPort int port;
    @Autowired ObjectMapper json;
    @Autowired JwtEncoder encoder;
    @Autowired JdbcTemplate jdbc;
    @Autowired @Qualifier("initializeAdministrator") ApplicationRunner initializeAdministrator;
    private final HttpClient http = HttpClient.newHttpClient();
    private Login admin;
    private String adminId;

    record Login(String access, String cookie, JsonNode user) {}

    @BeforeAll
    void bootstrap() throws Exception {
        Login first = signIn("phase1-admin", BOOTSTRAP);
        adminId = first.user().path("id").asText();
        assertThat(first.user().path("passwordChangeRequired").asBoolean()).isTrue();
        expect(request("GET", "/admin/users", null, first.access(), null, false), 403);
        expect(request("PATCH", "/users/me/password", Map.of("currentPassword", BOOTSTRAP,
                "newPassword", ADMIN_PASSWORD, "passwordConfirmation", ADMIN_PASSWORD), first.access(), null, false), 204);
        expect(request("GET", "/auth/me", null, first.access(), null, false), 401);
        expect(request("POST", "/auth/refresh", null, null, first.cookie(), true), 401);
        admin = signIn("phase1-admin", ADMIN_PASSWORD);
        assertThat(admin.user().path("passwordChangeRequired").asBoolean()).isFalse();
    }

    @Test
    void signupAndPasswordChangeRequireAtLeastEightCharacters() throws Exception {
        String login = newLogin();
        String initial = UUID.randomUUID().toString().substring(0, 8);
        var fields = signup(login);
        fields.put("password", initial.substring(0, 7));
        fields.put("passwordConfirmation", initial.substring(0, 7));
        expect(request("POST", "/auth/signup", fields, null, null, true), 400);
        fields.put("password", initial);
        fields.put("passwordConfirmation", initial);
        expect(request("POST", "/auth/signup", fields, null, null, true), 201);
        status(find(login).path("id").asText(), "APPROVED", "", 200);

        var session = signIn(login, initial);
        String replacement = "나의새비밀번호!";
        var change = new java.util.HashMap<>(Map.of("currentPassword", initial,
                "newPassword", replacement.substring(0, 7), "passwordConfirmation", replacement.substring(0, 7)));
        expect(request("PATCH", "/users/me/password", change, session.access(), null, false), 400);
        change.put("newPassword", replacement);
        change.put("passwordConfirmation", replacement);
        expect(request("PATCH", "/users/me/password", change, session.access(), null, false), 204);
        expect(login(login, initial), 401);
        signIn(login, replacement);
    }

    @Test
    void bootstrapDoesNotResetTheAdministratorAndListFiltersWork() throws Exception {
        initializeAdministrator.run(null);
        expect(login("phase1-admin", BOOTSTRAP), 401);
        assertThat(signIn("phase1-admin", ADMIN_PASSWORD).user().path("id").asText()).isEqualTo(adminId);
        var result = body(expect(request("GET", "/admin/users?role=ROLE_ADMIN&status=APPROVED",
                null, admin.access(), null, false), 200));
        assertThat(result.path("items").size()).isEqualTo(1);
        assertThat(result.path("items").get(0).path("id").asText()).isEqualTo(adminId);
    }

    @Test
    void signsUpAsPendingAndAllowsLoginOnlyAfterApproval() throws Exception {
        String user = newLogin();
        assertThat(availability("loginId", user)).isTrue();
        expect(request("POST", "/auth/signup", signup(user), null, null, true), 201);
        assertThat(availability("loginId", user.toUpperCase(java.util.Locale.ROOT))).isFalse();
        assertThat(availability("email", user + "@example.test")).isFalse();
        expect(request("POST", "/auth/signup", signup(user), null, null, true), 409);
        assertThat(body(expect(login(user, "incorrect-password"), 401)).path("code").asText()).isEqualTo("INVALID_CREDENTIALS");
        assertThat(body(expect(login(user, USER_PASSWORD), 403)).path("code").asText()).isEqualTo("PENDING");
        var member = find(user);
        assertThat(member.path("status").asText()).isEqualTo("PENDING");
        assertThat(member.path("roles").size()).isEqualTo(1);
        assertThat(member.path("roles").get(0).asText()).isEqualTo("ROLE_USER");
        String id = member.path("id").asText();
        status(id, "APPROVED", "", 200);
        assertThat(jdbc.queryForObject("select count(*) from tb_terms_agreement where user_id = ?", Integer.class, UUID.fromString(id))).isEqualTo(2);

        Login signedIn = signIn(user, USER_PASSWORD);
        expect(request("GET", "/auth/me", null, signedIn.access(), null, false), 200);
        expect(request("GET", "/admin/users", null, signedIn.access(), null, false), 403);
        expect(request("GET", "/admin/shorts/projects", null, signedIn.access(), null, false), 403);
        expect(request("GET", "/admin/dashboard", null, admin.access(), null, false), 200);
    }

    @Test
    void rejectsMissingConsentAndPrivilegedSignupFields() throws Exception {
        String user = newLogin();
        var forged = signup(user);
        forged.put("roles", List.of("ROLE_ADMIN"));
        forged.put("status", "APPROVED");
        expect(request("POST", "/auth/signup", forged, null, null, true), 400);
        var consent = signup(user);
        consent.put("privacyAccepted", false);
        expect(request("POST", "/auth/signup", consent, null, null, true), 400);
        assertThat(availability("loginId", user)).isTrue();
    }

    @Test
    void suspensionInvalidatesAllSessionsImmediatelyAndResumeRequiresNewLogin() throws Exception {
        String user = newLogin();
        String id = approved(user);
        Login first = signIn(user, USER_PASSWORD);
        Login second = signIn(user, USER_PASSWORD);
        status(id, "SUSPENDED", "", 400);
        status(id, "SUSPENDED", "관리 검토", 200);
        expect(request("GET", "/auth/me", null, first.access(), null, false), 401);
        expect(request("GET", "/auth/me", null, second.access(), null, false), 401);
        expect(request("POST", "/auth/refresh", null, null, first.cookie(), true), 401);
        assertThat(body(expect(login(user, USER_PASSWORD), 403)).path("code").asText()).isEqualTo("SUSPENDED");
        assertThat(body(expect(request("GET", "/admin/users/" + id + "/approval-logs", null, admin.access(), null, false), 200))
                .get(0).path("reason").asText()).isEqualTo("관리 검토");
        status(id, "APPROVED", "", 200);
        expect(request("GET", "/auth/me", null, second.access(), null, false), 401);
        signIn(user, USER_PASSWORD);
    }

    @Test
    void rejectionRequiresReasonAndCanBeReviewedAgain() throws Exception {
        String user = newLogin();
        expect(request("POST", "/auth/signup", signup(user), null, null, true), 201);
        String id = find(user).path("id").asText();
        status(id, "REJECTED", "   ", 400);
        status(id, "REJECTED", "검토 반려", 200);
        assertThat(body(expect(login(user, USER_PASSWORD), 403)).path("code").asText()).isEqualTo("REJECTED");
        status(id, "APPROVED", "재검토", 200);
        signIn(user, USER_PASSWORD);
    }

    @Test
    void rotatesRefreshAndRevokesTheFamilyWhenPreviousTokenIsReused() throws Exception {
        String user = newLogin();
        approved(user);
        Login before = signIn(user, USER_PASSWORD);
        var refreshed = expect(request("POST", "/auth/refresh", null, null, before.cookie(), true), 200);
        Login after = loginView(refreshed);
        assertThat(after.cookie()).isNotEqualTo(before.cookie());
        assertThat(after.access()).isNotEqualTo(before.access());
        assertThat(refreshed.headers().firstValue("Set-Cookie").orElseThrow()).contains("HttpOnly", "SameSite=Strict", "Path=/api/v1/auth");
        expect(request("GET", "/auth/me", null, after.access(), null, false), 200);
        expect(request("POST", "/auth/refresh", null, null, before.cookie(), true), 401);
        expect(request("GET", "/auth/me", null, after.access(), null, false), 401);
        expect(request("POST", "/auth/refresh", null, null, after.cookie(), true), 401);
    }

    @Test
    void serializesConcurrentRotationsAndDetectsReuse() throws Exception {
        String user = newLogin();
        approved(user);
        Login signedIn = signIn(user, USER_PASSWORD);
        var template = csrfRequest("POST", "/auth/refresh", null, null, signedIn.cookie(), true);
        var first = http.sendAsync(template, HttpResponse.BodyHandlers.ofString());
        var second = http.sendAsync(template, HttpResponse.BodyHandlers.ofString());
        CompletableFuture.allOf(first, second).join();
        assertThat(List.of(first.join().statusCode(), second.join().statusCode())).containsExactlyInAnyOrder(200, 401);
        var issued = loginView(first.join().statusCode() == 200 ? first.join() : second.join());
        expect(request("GET", "/auth/me", null, issued.access(), null, false), 401);
    }

    @Test
    void logoutAndPasswordChangeRevokeSessions() throws Exception {
        String user = newLogin();
        approved(user);
        Login first = signIn(user, USER_PASSWORD);
        expect(request("POST", "/auth/logout", null, null, first.cookie(), false), 403);
        expect(request("POST", "/auth/logout", null, null, first.cookie(), true), 204);
        expect(request("GET", "/auth/me", null, first.access(), null, false), 401);
        Login second = signIn(user, USER_PASSWORD);
        Login third = signIn(user, USER_PASSWORD);
        expect(request("PATCH", "/users/me/password", Map.of("currentPassword", USER_PASSWORD,
                "newPassword", ADMIN_PASSWORD, "passwordConfirmation", ADMIN_PASSWORD), second.access(), null, false), 204);
        expect(request("GET", "/auth/me", null, third.access(), null, false), 401);
        expect(login(user, USER_PASSWORD), 401);
        signIn(user, ADMIN_PASSWORD);
    }

    @Test
    void roleChangesRevokeSessionsAndLastAdministratorRemainsActive() throws Exception {
        status(adminId, "SUSPENDED", "권한 확인 테스트", 409);
        expect(request("PUT", "/admin/users/" + adminId + "/roles", Map.of("roles", List.of("ROLE_USER")), admin.access(), null, false), 409);

        String user = newLogin();
        String id = approved(user);
        Login regular = signIn(user, USER_PASSWORD);
        expect(request("PUT", "/admin/users/" + id + "/roles", Map.of("roles", List.of("ROLE_USER", "ROLE_ADMIN")), admin.access(), null, false), 200);
        expect(request("GET", "/auth/me", null, regular.access(), null, false), 401);
        var promoted = signIn(user, USER_PASSWORD);
        expect(request("GET", "/admin/dashboard", null, promoted.access(), null, false), 200);
        expect(request("PUT", "/admin/users/" + id + "/roles", Map.of("roles", List.of("ROLE_USER")), admin.access(), null, false), 200);
        expect(request("GET", "/auth/me", null, promoted.access(), null, false), 401);
    }

    @Test
    void rejectsInvalidSignatureExpiredWrongAudienceAndWrongIssuer() throws Exception {
        String user = newLogin();
        approved(user);
        Login signedIn = signIn(user, USER_PASSWORD);
        String token = signedIn.access();
        String[] parts = token.split("\\.");
        String changed = (parts[2].charAt(0) == 'A' ? "B" : "A") + parts[2].substring(1);
        expect(request("GET", "/auth/me", null, parts[0] + "." + parts[1] + "." + changed, null, false), 401);
        var decoded = json.readTree(Base64.getUrlDecoder().decode(parts[1]));
        for (String issue : List.of("expired", "audience", "issuer")) {
            var claims = JwtClaimsSet.builder()
                    .subject(decoded.path("sub").asText()).claim("sid", decoded.path("sid").asText())
                    .claim("roles", List.of("ROLE_USER")).id(newLogin()).issuedAt(Instant.now().minusSeconds(90))
                    .expiresAt(Instant.now().plusSeconds(issue.equals("expired") ? -10 : 60))
                    .issuer(issue.equals("issuer") ? "another-service" : "moment-studio")
                    .audience(List.of(issue.equals("audience") ? "other-client" : "moment-studio-web")).build();
            var issued = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims));
            expect(request("GET", "/auth/me", null, issued.getTokenValue(), null, false), 401);
        }
    }

    @Test
    void requiresCsrfAndUsesExplicitCorsAllowlist() throws Exception {
        expect(request("POST", LOGIN, Map.of("loginId", "phase1-admin", "password", ADMIN_PASSWORD), null, null, false), 403);
        var preflight = HttpRequest.newBuilder(uri("/auth/login"))
                .header("Origin", "https://untrusted.example.test").header("Access-Control-Request-Method", "POST")
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody()).build();
        var denied = expect(http.send(preflight, HttpResponse.BodyHandlers.ofString()), 403);
        assertThat(denied.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
    }

    @Test
    void isolatesProjectsAndResolvesMemberPolicyBeforeDefaults() throws Exception {
        String login = newLogin();
        String memberId = approved(login);
        String bearer = signIn(login, USER_PASSWORD).access();
        var initial = body(expect(request("GET", "/users/me/policy", null, bearer, null, false), 200));
        assertThat(initial.path("limits").path("maxFiles").asInt()).isEqualTo(50);
        expect(request("PUT", "/admin/users/" + memberId + "/quota", Map.of("maxFiles", 3), bearer, null, false), 403);
        expect(request("PUT", "/admin/users/" + memberId + "/quota", Map.of("maxFiles", 3), admin.access(), null, false), 200);
        var policy = body(expect(request("GET", "/users/me/policy", null, bearer, null, false), 200));
        assertThat(policy.path("limits").path("maxFiles").asInt()).isEqualTo(3);
        assertThat(policy.path("limits").path("maxDurationSeconds").asInt()).isEqualTo(60);
        var administratorPolicy = body(expect(request("GET", "/users/me/policy", null, admin.access(), null, false), 200));
        assertThat(administratorPolicy.path("administratorExemption").asBoolean()).isTrue();
        assertThat(administratorPolicy.path("limits").isNull()).isTrue();

        var project = body(expect(request("POST", "/projects", Map.of("title", " 첫 프로젝트 "), bearer, null, false), 201));
        assertThat(project.path("title").asText()).isEqualTo("첫 프로젝트");
        String path = "/projects/" + project.path("id").asText();
        expect(request("GET", path, null, admin.access(), null, false), 404);
        expect(request("DELETE", path, null, admin.access(), null, false), 404);
        expect(request("PATCH", path, Map.of("title", "변경"), bearer, null, false), 200);
        var list = body(expect(request("GET", "/projects", null, bearer, null, false), 200));
        assertThat(list.path("items").get(0).path("title").asText()).isEqualTo("변경");
        expect(request("DELETE", path, null, bearer, null, false), 204);
        expect(request("GET", path, null, bearer, null, false), 404);
    }

    @Test
    void validatesPhotosAndAppliesQuotaToConcurrentUploads() throws Exception {
        String login = newLogin();
        String member = approved(login);
        String token = signIn(login, USER_PASSWORD).access();
        expect(request("PUT", "/admin/users/" + member + "/quota", Map.of("maxFiles", 1), admin.access(), null, false), 200);
        String project = body(expect(request("POST", "/projects", Map.of("title", "사진 테스트"), token, null, false), 201))
                .path("id").asText();
        String path = "/projects/" + project + "/media";
        expect(http.send(upload(path, new byte[]{0, 0, 0}, token), HttpResponse.BodyHandlers.ofString()), 415);
        var first = http.sendAsync(upload(path, photo(1), token), HttpResponse.BodyHandlers.ofString());
        var second = http.sendAsync(upload(path, photo(2), token), HttpResponse.BodyHandlers.ofString());
        CompletableFuture.allOf(first, second).join();
        assertThat(List.of(first.join().statusCode(), second.join().statusCode())).containsExactlyInAnyOrder(201, 422);
        var stored = body(expect(request("GET", path, null, token, null, false), 200));
        assertThat(stored.path("usage").path("count").asInt()).isEqualTo(1);
        expect(request("GET", path, null, admin.access(), null, false), 404);
        String id = stored.path("items").get(0).path("id").asText();
        expect(request("DELETE", path + "/" + id, null, token, null, false), 204);
        expect(http.send(upload(path, photo(3), token), HttpResponse.BodyHandlers.ofString()), 201);
    }

    @Test
    void enforcesFiftyPhotosForMembersAndExemptsAdministrators() throws Exception {
        String login = newLogin();
        approved(login);
        String member = signIn(login, USER_PASSWORD).access();
        String memberProject = body(expect(request("POST", "/projects", Map.of("title", "일반 한도"), member, null, false), 201))
                .path("id").asText();
        String adminProject = body(expect(request("POST", "/projects", Map.of("title", "관리자 대량"), admin.access(), null, false), 201))
                .path("id").asText();
        String memberPath = "/projects/" + memberProject + "/media";
        String adminPath = "/projects/" + adminProject + "/media";
        for (int i = 1; i <= 51; i++) {
            byte[] image = photo(i * 100003);
            expect(http.send(upload(memberPath, image, member), HttpResponse.BodyHandlers.ofString()), i == 51 ? 422 : 201);
            expect(http.send(upload(adminPath, image, admin.access()), HttpResponse.BodyHandlers.ofString()), 201);
        }
        var page = body(expect(request("GET", adminPath, null, admin.access(), null, false), 200));
        assertThat(page.path("usage").path("count").asInt()).isEqualTo(51);
        assertThat(page.path("hasMore").asBoolean()).isTrue();
        assertThat(body(expect(request("GET", adminPath + "?page=1", null, admin.access(), null, false), 200))
                .path("items").size()).isEqualTo(1);
    }

    @Test
    void inspectsHeicAndMoviesUsingTheirContents() throws Exception {
        String login = newLogin();
        approved(login);
        String token = signIn(login, USER_PASSWORD).access();
        String project = body(expect(request("POST", "/projects", Map.of("title", "혼합 원본"), token, null, false), 201))
                .path("id").asText();
        String path = "/projects/" + project + "/media";
        try (var fixture = getClass().getResourceAsStream("/fixtures/still.heic")) {
            var heic = body(expect(http.send(upload(path, fixture.readAllBytes(), token), HttpResponse.BodyHandlers.ofString()), 201));
            assertThat(heic.path("format").asText()).isEqualTo("heic");
            assertThat(heic.path("durationMs").isNull()).isTrue();
        }
        for (var format : List.of("mp4", "mov")) {
            var video = body(expect(http.send(upload(path, movie(format), token), HttpResponse.BodyHandlers.ofString()), 201));
            assertThat(video.path("format").asText()).isEqualTo(format);
            assertThat(video.path("durationMs").asInt()).isEqualTo(2000);
            assertThat(video.path("audio").asBoolean()).isTrue();
        }
    }

    @Test
    void mediaModerationRequiresConsentAndPreventsBlockedOrUncheckedUploads() throws Exception {
        String token = admin.access();
        String media = project(token, "콘텐츠 검사") + "/media";
        var policy = body(expect(request("GET", "/users/me/media-moderation", null, token, null, false), 200));
        assertThat(policy.path("enabled").asBoolean()).isTrue();
        byte[] photo = photo(0xff6a7b8c);
        MODERATION_REQUEST.set(null);
        var consent = body(expect(http.send(upload(media, photo, token, "review-block.png", false),
                HttpResponse.BodyHandlers.ofString()), 422));
        assertThat(consent.path("code").asText()).isEqualTo("MEDIA_MODERATION_CONSENT_REQUIRED");
        assertThat(MODERATION_REQUEST.get()).isNull();

        var blocked = body(expect(http.send(upload(media, photo, token, "review-block.png", true),
                HttpResponse.BodyHandlers.ofString()), 422));
        assertThat(blocked.path("code").asText()).isEqualTo("MEDIA_CONTENT_BLOCKED");
        var reviewed = json.readTree(MODERATION_REQUEST.get());
        assertThat(reviewed.path("model").asText()).isEqualTo("omni-moderation-latest");
        assertThat(reviewed.path("input").size()).isEqualTo(2);
        assertThat(reviewed.path("input").path(1).path("image_url").path("url").asText()).startsWith("data:image/jpeg;base64,");

        var blockedVideo = body(expect(http.send(upload(media, movie("mp4"), token, "review-block.mp4", true),
                HttpResponse.BodyHandlers.ofString()), 422));
        assertThat(blockedVideo.path("code").asText()).isEqualTo("MEDIA_CONTENT_BLOCKED");
        assertThat(json.readTree(MODERATION_REQUEST.get()).path("input").size()).isEqualTo(6);

        var unavailable = body(expect(http.send(upload(media, photo, token, "review-unavailable.png", true),
                HttpResponse.BodyHandlers.ofString()), 503));
        assertThat(unavailable.path("code").asText()).isEqualTo("MEDIA_MODERATION_UNAVAILABLE");
        assertThat(body(expect(request("GET", media, null, token, null, false), 200)).path("items").size()).isZero();
        expect(http.send(upload(media, photo, token), HttpResponse.BodyHandlers.ofString()), 201);
        assertThat(body(expect(request("GET", media, null, token, null, false), 200)).path("items").size()).isEqualTo(1);
    }

    @Test
    void encryptedTextRoundTripsAndRejectsWrongKeys() {
        String secret = UUID.randomUUID().toString();
        String text = "암호화 검증 문장";
        byte[] first = jdbc.queryForObject("select public.moment_encrypt_text(?,?)", byte[].class, text, secret);
        byte[] second = jdbc.queryForObject("select public.moment_encrypt_text(?,?)", byte[].class, text, secret);
        assertThat(first).isNotEqualTo(second);
        assertThat(jdbc.queryForObject("select public.moment_decrypt_text(?,?)", String.class, first, secret)).isEqualTo(text);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.queryForObject(
                "select public.moment_decrypt_text(?,?)", String.class, first, UUID.randomUUID().toString()))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test
    void administratorPromptCreatesDownloadableVideoThroughVeo() throws Exception {
        String path = "/admin/shorts/prompt-videos";
        String memberLogin = newLogin();
        approved(memberLogin);
        String member = signIn(memberLogin, USER_PASSWORD).access();
        String token = admin.access();
        var input = Map.of("prompt", "저녁 하늘과 잔잔한 파도", "aspect", "9:16", "consent", true);
        expect(request("POST", path, input, member, null, false), 403);
        expect(request("POST", path, Map.of("prompt", "저녁 하늘", "aspect", "9:16", "seconds", 30,
                "mode", "LOW_COST", "caption", "바닷가", "consent", true), member, null, false), 403);
        expect(request("POST", path + "/" + UUID.randomUUID() + "/scenes/1/regenerate",
                Map.of("prompt", "밝은 하늘", "consent", true), member, null, false), 403);
        expect(request("POST", path, Map.of("prompt", "파도", "aspect", "9:16", "consent", false), token, null, false), 400);
        expect(request("POST", path, input, token, null, false), 422);

        VEO_DONE.set(false);
        VEO_VIDEO.set(movie("mp4", "8"));
        jdbc.update("""
                update tb_service_settings set monthly_ai_budget_krw =
                    (select coalesce(sum(reserved_krw),0)+777 from tb_ai_edit_reservation)
                """);
        try {
            var creation = body(expect(request("POST", path, input, token, null, false), 202));
            assertThat(creation.path("status").asText()).isEqualTo("QUEUED");
            String id = creation.path("id").asText();
            expect(request("POST", path, input, token, null, false), 409);
            VEO_DONE.set(true);
            boolean done = false;
            for (int attempt = 0; attempt < 40; attempt++) {
                var item = body(expect(request("GET", path, null, token, null, false), 200)).path("items").get(0);
                if (item.path("status").asText().equals("COMPLETED")) { done = true; break; }
                Thread.sleep(300);
            }
            assertThat(done).isTrue();
            assertThat(json.readTree(VEO_REQUEST.get()).path("instances").path(0).path("prompt").asText())
                    .isEqualTo(input.get("prompt"));
            assertThat(json.readTree(VEO_REQUEST.get()).path("parameters").path("aspectRatio").asText()).isEqualTo("9:16");
            assertThat(jdbc.queryForObject("select prompt_ciphertext is null from tb_prompt_video where id=?",
                    Boolean.class, UUID.fromString(id))).isTrue();
            expect(request("GET", path + "/" + id + "/download", null, token, null, false), 200);
            expect(request("GET", path + "/" + id + "/download", null, member, null, false), 403);
        } finally {
            jdbc.update("update tb_service_settings set monthly_ai_budget_krw=0");
            jdbc.update("delete from tb_ai_edit_reservation where reserved_krw=777");
        }
    }

    @Test
    void multiScenePromptReservesAllScenesAndJoinsThemInOrder() throws Exception {
        String path = "/admin/shorts/prompt-videos";
        String token = admin.access();
        var input = Map.of("prompt", "파도가 밀려오는 저녁 해변", "aspect", "9:16", "seconds", 30, "consent", true);
        VEO_SUBMISSIONS.clear();
        VEO_DONE.set(true);
        VEO_VIDEO.set(movie("mp4", "8"));
        try {
            promptBudget(3 * 777);
            expect(request("POST", path, input, token, null, false), 422);
            assertThat(VEO_SUBMISSIONS).isEmpty();
            promptBudget(4 * 777);
            var creation = body(expect(request("POST", path, input, token, null, false), 202));
            String id = creation.path("id").asText();
            assertThat(creation.path("seconds").asInt()).isEqualTo(30);
            assertThat(creation.path("totalScenes").asInt()).isEqualTo(4);
            var finished = awaitPromptVideo(path, id, token);
            assertThat(finished.path("status").asText()).isEqualTo("COMPLETED");
            assertThat(finished.path("completedScenes").asInt()).isEqualTo(4);
            assertThat(VEO_SUBMISSIONS).hasSize(4);
            for (int i = 0; i < 4; i++) {
                var request = json.readTree(VEO_SUBMISSIONS.get(i));
                assertThat(request.path("instances").path(0).path("prompt").asText())
                        .contains("shot " + (i + 1) + " of 4", "파도가 밀려오는 저녁 해변");
                assertThat(request.path("parameters").path("aspectRatio").asText()).isEqualTo("9:16");
            }
            var response = http.send(HttpRequest.newBuilder(uri(path + "/" + id + "/download"))
                    .header("Authorization", "Bearer " + token).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
            assertThat(response.statusCode()).isEqualTo(200);
            var file = java.nio.file.Files.createTempFile(TEST_STORAGE, "sequence-", ".mp4");
            java.nio.file.Files.write(file, response.body());
            var metadata = inspectOutput(file);
            assertThat(metadata.path("format").path("duration").asDouble())
                    .isCloseTo(30, org.assertj.core.data.Offset.offset(0.08));
            assertThat(metadata.path("streams").get(0).path("width").asInt()).isEqualTo(720);
            assertThat(metadata.path("streams").get(0).path("height").asInt()).isEqualTo(1280);

            assertThat(finished.path("canRegenerate").asBoolean()).isTrue();
            VEO_SUBMISSIONS.clear();
            VEO_VIDEO.set(movie("mp4", "8", "red"));
            promptBudget(777);
            var replaced = body(expect(request("POST", path + "/" + id + "/scenes/2/regenerate",
                    Map.of("prompt", "새벽의 다른 장면", "consent", true), token, null, false), 202));
            String replacementId = replaced.path("id").asText();
            assertThat(replacementId).isNotEqualTo(id);
            assertThat(replaced.path("replacementScene").asInt()).isEqualTo(2);
            var revised = awaitPromptVideo(path, replacementId, token);
            assertThat(revised.path("status").asText()).isEqualTo("COMPLETED");
            assertThat(revised.path("completedScenes").asInt()).isEqualTo(1);
            assertThat(VEO_SUBMISSIONS).singleElement().asString().contains("새벽의 다른 장면");
            var revisedDownload = http.send(HttpRequest.newBuilder(uri(path + "/" + replacementId + "/download"))
                    .header("Authorization", "Bearer " + token).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
            assertThat(revisedDownload.statusCode()).isEqualTo(200);
            var revisedFile = java.nio.file.Files.createTempFile(TEST_STORAGE, "revised-", ".mp4");
            java.nio.file.Files.write(revisedFile, revisedDownload.body());
            assertThat(inspectOutput(revisedFile).path("format").path("duration").asDouble())
                    .isCloseTo(30, org.assertj.core.data.Offset.offset(0.08));
            assertFrameColor(revisedFile, "2", false);
            assertFrameColor(revisedFile, "9", true);
            assertFrameColor(revisedFile, "17", false);
            var original = http.send(HttpRequest.newBuilder(uri(path + "/" + id + "/download"))
                    .header("Authorization", "Bearer " + token).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
            assertThat(original.body()).isEqualTo(response.body());
        } finally {
            clearPromptBudget();
        }
    }

    @Test
    void lowCostPromptCreatesThirtySecondsWithOneProviderCall() throws Exception {
        String path = "/admin/shorts/prompt-videos";
        String token = admin.access();
        var input = Map.of("prompt", "해 질 무렵 바닷가", "aspect", "9:16", "seconds", 30,
                "mode", "LOW_COST", "caption", "오늘도 수고했어요", "consent", true);
        VEO_SUBMISSIONS.clear();
        VEO_DONE.set(true);
        VEO_VIDEO.set(movie("mp4", "8"));
        promptBudget(777);
        try {
            var created = body(expect(request("POST", path, input, token, null, false), 202));
            String id = created.path("id").asText();
            assertThat(created.path("totalScenes").asInt()).isEqualTo(1);
            assertThat(created.path("mode").asText()).isEqualTo("LOW_COST");
            var finished = awaitPromptVideo(path, id, token);
            assertThat(finished.path("status").asText()).isEqualTo("COMPLETED");
            assertThat(finished.path("completedScenes").asInt()).isEqualTo(1);
            assertThat(VEO_SUBMISSIONS).singleElement().asString()
                    .contains("해 질 무렵 바닷가").doesNotContain("오늘도 수고했어요");
            assertThat(jdbc.queryForObject("select caption_ciphertext is null from tb_prompt_video where id=?",
                    Boolean.class, UUID.fromString(id))).isTrue();
            var response = http.send(HttpRequest.newBuilder(uri(path + "/" + id + "/download"))
                    .header("Authorization", "Bearer " + token).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
            assertThat(response.statusCode()).isEqualTo(200);
            var file = java.nio.file.Files.createTempFile(TEST_STORAGE, "low-cost-", ".mp4");
            java.nio.file.Files.write(file, response.body());
            assertThat(inspectOutput(file).path("format").path("duration").asDouble())
                    .isCloseTo(30, org.assertj.core.data.Offset.offset(0.08));
        } finally {
            clearPromptBudget();
        }
    }

    @Test
    void failedSceneSubmissionDoesNotRepeatOrPublishPartialOutput() throws Exception {
        String path = "/admin/shorts/prompt-videos";
        String token = admin.access();
        VEO_SUBMISSIONS.clear();
        VEO_DONE.set(true);
        VEO_VIDEO.set(movie("mp4", "8"));
        VEO_FAILURE_AT.set(2);
        promptBudget(4 * 777);
        try {
            var creation = body(expect(request("POST", path, Map.of("prompt", "봄", "aspect", "16:9", "seconds", 30,
                    "consent", true), token, null, false), 202));
            String id = creation.path("id").asText();
            var failed = awaitPromptVideo(path, id, token);
            assertThat(failed.path("status").asText()).isEqualTo("FAILED");
            assertThat(failed.path("completedScenes").asInt()).isEqualTo(1);
            assertThat(failed.path("errorCode").asText()).isEqualTo("PROVIDER_ERROR");
            expect(request("GET", path + "/" + id + "/download", null, token, null, false), 404);
            assertThat(VEO_SUBMISSIONS).hasSize(2);
            assertThat(jdbc.queryForObject("select prompt_ciphertext is null from tb_prompt_video where id=?",
                    Boolean.class, UUID.fromString(id))).isTrue();
        } finally {
            VEO_FAILURE_AT.set(0);
            clearPromptBudget();
        }
    }

    private void promptBudget(int newBudget) {
        jdbc.update("""
                update tb_service_settings set monthly_ai_budget_krw =
                    (select coalesce(sum(reserved_krw),0)+? from tb_ai_edit_reservation)
                """, newBudget);
    }

    @Test
    void promptBatchReservesEveryResultAndDownloadsBothVideos() throws Exception {
        String path = "/admin/shorts/prompt-videos";
        String token = admin.access();
        var video = Map.of("prompt", "빗방울이 떨어지는 호수", "aspect", "9:16", "seconds", 8, "consent", true);
        var input = Map.of("video", video, "count", 2);
        VEO_DONE.set(false);
        VEO_VIDEO.set(movie("mp4", "8"));
        try {
            promptBudget(777);
            expect(request("POST", path + "/batch", input, token, null, false), 422);
            promptBudget(2 * 777);
            var jobs = body(expect(request("POST", path + "/batch", input, token, null, false), 202));
            assertThat(jobs.size()).isEqualTo(2);
            String first = jobs.get(0).path("id").asText();
            String second = jobs.get(1).path("id").asText();
            assertThat(first).isNotEqualTo(second);
            expect(request("POST", path + "/batch", input, token, null, false), 409);
            VEO_DONE.set(true);
            assertThat(awaitPromptVideo(path, first, token).path("status").asText()).isEqualTo("COMPLETED");
            assertThat(awaitPromptVideo(path, second, token).path("status").asText()).isEqualTo("COMPLETED");
            var archive = HttpRequest.newBuilder(uri(path + "/archive?clips=" + first + "&clips=" + second))
                    .header("Authorization", "Bearer " + token).GET().build();
            var response = http.send(archive, HttpResponse.BodyHandlers.ofByteArray());
            assertThat(response.statusCode()).isEqualTo(200);
            try (var zip = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(response.body()))) {
                assertThat(zip.getNextEntry().getName()).isEqualTo("short-" + first + ".mp4");
                assertThat(zip.readAllBytes()).isNotEmpty();
                assertThat(zip.getNextEntry().getName()).isEqualTo("short-" + second + ".mp4");
                assertThat(zip.readAllBytes()).isNotEmpty();
                assertThat(zip.getNextEntry()).isNull();
            }
        } finally {
            VEO_DONE.set(true);
            clearPromptBudget();
        }
    }

    private void clearPromptBudget() {
        jdbc.update("update tb_service_settings set monthly_ai_budget_krw=0");
        jdbc.update("delete from tb_ai_edit_reservation where reserved_krw in (777,1554,3108)");
    }

    private JsonNode awaitPromptVideo(String path, String id, String token) throws Exception {
        for (int attempt = 0; attempt < 100; attempt++) {
            var items = body(expect(request("GET", path, null, token, null, false), 200)).path("items");
            for (var item : items) {
                if (id.equals(item.path("id").asText()) && List.of("COMPLETED", "FAILED").contains(item.path("status").asText())) {
                    return item;
                }
            }
            Thread.sleep(350);
        }
        throw new AssertionError("Prompt video did not reach a terminal state");
    }

    @Test
    void shortsLinksNormalizePublicReferencesAndRejectUnapprovedImports() throws Exception {
        String root = "/admin/shorts/projects";
        String token = admin.access();
        var project = body(expect(request("POST", root, Map.of("title", "출처 링크", "rightsConfirmed", true), token, null, false), 201));
        String path = root + "/" + project.path("id").asText();
        expect(request("POST", path + "/link", Map.of("url", "https://127.0.0.1/video.mp4", "rightsConfirmed", true),
                token, null, false), 400);
        var youtube = body(expect(request("POST", path + "/link", Map.of("url", "https://youtu.be/abcd1234XYZ?si=test",
                "rightsConfirmed", true), token, null, false), 200));
        assertThat(youtube.path("reference").path("url").asText()).isEqualTo("https://www.youtube.com/watch?v=abcd1234XYZ");
        assertThat(youtube.path("source").isNull()).isTrue();
        expect(request("POST", path + "/link", Map.of("url", "https://tv.naver.com/v/123456", "rightsConfirmed", true),
                token, null, false), 200);
        var details = body(expect(request("GET", path, null, token, null, false), 200));
        assertThat(details.path("reference").path("platform").asText()).isEqualTo("NAVER");
        assertThat(details.path("source").isNull()).isTrue();
    }

    @Test
    void shortsWorkflowsListSeparatelyAndEnforceTheirInput() throws Exception {
        String root = "/admin/shorts/projects";
        String token = admin.access();
        var file = body(expect(request("POST", root, Map.of("title", "파일 작업", "rightsConfirmed", true, "workflow", "UPLOAD"),
                token, null, false), 201)).path("id").asText();
        var link = body(expect(request("POST", root, Map.of("title", "링크 작업", "rightsConfirmed", true, "workflow", "LINK"),
                token, null, false), 201)).path("id").asText();
        var uploads = body(expect(request("GET", root + "?workflow=UPLOAD", null, token, null, false), 200));
        var links = body(expect(request("GET", root + "?workflow=LINK", null, token, null, false), 200));
        assertThat(uploads.path("items").toString()).contains(file).doesNotContain(link);
        assertThat(links.path("items").toString()).contains(link).doesNotContain(file);
        var reference = Map.of("url", "https://youtu.be/abcd1234XYZ", "rightsConfirmed", true);
        expect(request("POST", root + "/" + file + "/link", reference, token, null, false), 400);
        expect(request("POST", root + "/" + link + "/link", reference, token, null, false), 200);
        expect(http.send(upload(root + "/" + link + "/source", photo(0xff112233), token),
                HttpResponse.BodyHandlers.ofString()), 400);
        var detail = body(expect(request("GET", root + "/" + link, null, token, null, false), 200));
        assertThat(detail.path("workflow").asText()).isEqualTo("LINK");
        assertThat(detail.path("source").isNull()).isTrue();
        assertThat(detail.path("reference").path("platform").asText()).isEqualTo("YOUTUBE");
    }

    @Test
    void mediaReviewRequiresAdminAndAllowsOneIdenticalUpload() throws Exception {
        String memberLogin = newLogin();
        approved(memberLogin);
        String member = signIn(memberLogin, USER_PASSWORD).access();
        String path = project(member, "재검토 테스트") + "/media";
        byte[] content = photo(0xff890016);
        var blocked = body(expect(http.send(upload(path, content, member, "review-block.png", true),
                HttpResponse.BodyHandlers.ofString()), 422));
        assertThat(blocked.path("message").asText()).contains("재검토 번호");
        var cases = body(expect(request("GET", "/admin/media-reviews", null, admin.access(), null, false), 200));
        String id = cases.path("items").get(0).path("id").asText();
        assertThat(blocked.path("message").asText()).endsWith(id);
        String action = "/admin/media-reviews/" + id + "/decision";
        var approval = Map.of("approve", true, "reason", "원본을 확인해 오탐으로 판단했습니다.");
        expect(request("POST", action, approval, member, null, false), 403);
        expect(request("POST", action, approval, admin.access(), null, false), 200);
        expect(request("POST", action, approval, admin.access(), null, false), 409);
        expect(http.send(upload(path, photo(0xff122036), member, "review-block.png", true),
                HttpResponse.BodyHandlers.ofString()), 422);
        expect(http.send(upload(path, content, member, "review-block.png", false),
                HttpResponse.BodyHandlers.ofString()), 422);
        expect(http.send(upload(path, content, member, "review-block.png", true),
                HttpResponse.BodyHandlers.ofString()), 201);
        expect(http.send(upload(path, content, member, "review-block.png", true),
                HttpResponse.BodyHandlers.ofString()), 422);
    }

    @Test
    void shortsHighlightsChooseNonoverlappingWindowsFromDistinctScenes() throws Exception {
        String root = "/admin/shorts/projects";
        String token = admin.access();
        var project = body(expect(request("POST", root, Map.of("title", "화면 하이라이트", "rightsConfirmed", true),
                token, null, false), 201));
        String path = root + "/" + project.path("id").asText();
        expect(http.send(upload(path + "/source", highlightMovie(30), token), HttpResponse.BodyHandlers.ofString()), 201);
        var highlights = body(expect(request("POST", path + "/highlights", Map.of("seconds", 30, "count", 2), token, null, false), 200));
        assertThat(highlights.path("mode").asText()).isEqualTo("VISUAL");
        var cuts = highlights.path("cuts");
        assertThat(cuts.size()).isEqualTo(2);
        assertThat(cuts.get(0).path("start").asInt()).isZero();
        assertThat(cuts.get(1).path("start").asInt()).isEqualTo(480);
        assertThat(cuts.get(1).path("length").asInt()).isEqualTo(300);
        var automatic = body(expect(request("POST", path + "/highlights", Map.of(), token, null, false), 200)).path("cuts");
        assertThat(automatic.size()).isEqualTo(5);
        for (var cut : automatic) {
            assertThat(cut.path("length").asInt()).isBetween(50, 299);
        }
    }

    private static byte[] movie(String format) throws Exception { return movie(format, "2"); }

    private static byte[] movie(String format, String seconds) throws Exception {
        return movie(format, seconds, "blue");
    }

    private static byte[] movie(String format, String seconds, String color) throws Exception {
        var file = java.nio.file.Files.createTempFile(TEST_STORAGE, "source-", "." + format);
        var process = new ProcessBuilder("ffmpeg", "-nostdin", "-loglevel", "error", "-y",
                "-f", "lavfi", "-i", "color=c=" + color + ":size=160x120:rate=30",
                "-f", "lavfi", "-i", "sine=frequency=420:sample_rate=48000",
                "-t", seconds, "-c:v", "libx264", "-threads", "2", "-c:a", "aac", file.toString())
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        assertThat(process.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        assertThat(process.exitValue()).isZero();
        return java.nio.file.Files.readAllBytes(file);
    }

    private static byte[] highlightMovie(int segmentSeconds) throws Exception {
        var file = java.nio.file.Files.createTempFile(TEST_STORAGE, "highlights-", ".mp4");
        try {
            var process = new ProcessBuilder("ffmpeg", "-nostdin", "-loglevel", "error", "-y",
                    "-f", "lavfi", "-i", "color=c=red:size=160x120:rate=10:d=" + segmentSeconds,
                    "-f", "lavfi", "-i", "color=c=black:size=160x120:rate=10:d=" + segmentSeconds,
                    "-f", "lavfi", "-i", "color=c=blue:size=160x120:rate=10:d=" + segmentSeconds,
                    "-filter_complex", "[0:v][1:v][2:v]concat=n=3:v=1:a=0",
                    "-c:v", "libx264", "-threads", "1", file.toString())
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            assertThat(process.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            assertThat(process.exitValue()).isZero();
            return java.nio.file.Files.readAllBytes(file);
        } finally {
            java.nio.file.Files.deleteIfExists(file);
        }
    }

    @Test
    void shortsProjectsRequireAdministratorRightsAndAnEligibleSource() throws Exception {
        String memberLogin = newLogin();
        approved(memberLogin);
        String member = signIn(memberLogin, USER_PASSWORD).access();
        String root = "/admin/shorts/projects";
        expect(request("GET", root, null, member, null, false), 403);
        expect(request("POST", root, Map.of("title", "숏폼", "rightsConfirmed", false),
                admin.access(), null, false), 400);
        var created = body(expect(request("POST", root, Map.of("title", "숏폼", "rightsConfirmed", true),
                admin.access(), null, false), 201));
        String id = created.path("id").asText();
        String project = root + "/" + id;
        expect(request("GET", "/projects/" + id, null, admin.access(), null, false), 404);
        expect(request("GET", project, null, member, null, false), 403);
        expect(http.send(upload(project + "/source", photo(33), admin.access()),
                HttpResponse.BodyHandlers.ofString()), 422);
        byte[] source = shortsMovie();
        var uploaded = body(expect(http.send(upload(project + "/source", source, admin.access()),
                HttpResponse.BodyHandlers.ofString()), 201));
        assertThat(uploaded.path("durationMs").asInt()).isEqualTo(62_000);
        expect(http.send(upload(project + "/source", source, admin.access()),
                HttpResponse.BodyHandlers.ofString()), 409);
        var details = body(expect(request("GET", project, null, admin.access(), null, false), 200));
        assertThat(details.path("source").path("id").asText()).isEqualTo(uploaded.path("id").asText());
    }

    @Test
    void serviceSettingsControlRegistrationVideoIntakeAndNewFileRetention() throws Exception {
        String endpoint = "/admin/service-settings";
        String login = newLogin();
        approved(login);
        String member = signIn(login, USER_PASSWORD).access();
        String base = project(member, "운영 설정");
        storedSource(base, photo(0x112233), member);
        expect(request("GET", endpoint, null, member, null, false), 403);
        expect(request("GET", "/admin/audit", null, member, null, false), 403);
        expect(request("GET", "/admin/video-overview", null, member, null, false), 403);
        var original = body(expect(request("GET", endpoint, null, admin.access(), null, false), 200)).path("settings");
        var replacement = new java.util.HashMap<>(Map.of("registrationOpen", false, "videoPaused", true,
                "retentionHours", 2, "monthlyAiBudgetKrw", 15000, "notice", "점검 테스트"));
        try {
            expect(request("PUT", endpoint, replacement, admin.access(), null, false), 200);
            var availability = body(expect(request("GET", "/service-status", null, null, null, false), 200));
            assertThat(availability.path("notice").asText()).isEqualTo("점검 테스트");
            assertThat(availability.has("monthlyAiBudgetKrw")).isFalse();
            expect(request("POST", "/auth/signup", signup(newLogin()), null, null, true), 503);
            expect(request("POST", base + "/render", Map.of("aspect", "PORTRAIT"), member, null, false), 503);
            expect(http.send(upload(base + "/media", photo(0x445577), member), HttpResponse.BodyHandlers.ofString()), 503);

            replacement.put("videoPaused", false);
            expect(request("PUT", endpoint, replacement, admin.access(), null, false), 200);
            var accepted = body(expect(http.send(upload(base + "/media", photo(0x445577), member),
                    HttpResponse.BodyHandlers.ofString()), 201));
            assertThat(Instant.parse(accepted.path("expiresAt").asText()))
                    .isBetween(Instant.now().plusSeconds(7150), Instant.now().plusSeconds(7250));

            var operations = body(expect(request("GET", "/admin/video-overview", null, admin.access(), null, false), 200));
            assertThat(operations.path("storage").path("sourceBytes").asLong()).isPositive();
            var audit = body(expect(request("GET", "/admin/audit", null, admin.access(), null, false), 200));
            assertThat(audit.path("items").get(0).path("action").asText()).isEqualTo("SERVICE_SETTINGS_CHANGED");
        } finally {
            expect(request("PUT", endpoint, original, admin.access(), null, false), 200);
        }
    }

    @Test
    void withdrawalRevokesEverySessionAndSchedulesProjectFilesForDeletion() throws Exception {
        String endpoint = "/users/me/withdraw";
        expect(request("POST", endpoint, Map.of("currentPassword", ADMIN_PASSWORD), admin.access(), null, false), 409);
        String login = newLogin();
        UUID owner = UUID.fromString(approved(login));
        var first = signIn(login, USER_PASSWORD);
        var other = signIn(login, USER_PASSWORD);
        String base = project(first.access(), "탈퇴 테스트");
        storedSource(base, photo(0x226699), first.access());
        expect(request("POST", endpoint, Map.of("currentPassword", "wrong-password"), first.access(), null, false), 400);
        expect(request("GET", base, null, other.access(), null, false), 200);
        expect(request("POST", endpoint, Map.of("currentPassword", USER_PASSWORD), first.access(), null, false), 204);

        expect(request("GET", base, null, first.access(), null, false), 401);
        expect(request("GET", "/auth/me", null, other.access(), null, false), 401);
        expect(request("POST", "/auth/refresh", null, null, other.cookie(), true), 401);
        expect(login(login, USER_PASSWORD), 401);
        assertThat(jdbc.queryForObject("select user_status from tb_user where user_id = ?", String.class, owner)).isEqualTo("WITHDRAWN");
        assertThat(jdbc.queryForObject("select login_id from tb_user where user_id = ?", String.class, owner)).isNotEqualTo(login);
        assertThat(jdbc.queryForObject("select count(*) from tb_video_project where owner_id = ? and deleted_at is not null",
                Long.class, owner)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from tb_audit_log where user_id = ? and action = 'ACCOUNT_WITHDRAWN'",
                Long.class, owner)).isEqualTo(1);
    }

    @Test
    void administratorsCanCancelAndRetryMemberJobsWithoutAccessToTheirVideoFiles() throws Exception {
        String root = "/admin/video-jobs";
        String login = newLogin();
        String owner = approved(login);
        String bearer = signIn(login, USER_PASSWORD).access();
        String base = project(bearer, "작업 관리");
        storedSource(base, photo(0x226699), bearer);
        expect(request("GET", root, null, bearer, null, false), 403);

        String retried;
        try (var connection = java.util.Objects.requireNonNull(jdbc.getDataSource()).getConnection()) {
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                statement.execute("select pg_advisory_xact_lock(73610431)");
            }
            var job = body(expect(request("POST", base + "/render", Map.of("aspect", "PORTRAIT"),
                    bearer, null, false), 202));
            String id = job.path("id").asText();
            var listing = body(expect(request("GET", root + "?owner=" + owner + "&kind=PROJECT&status=QUEUED",
                    null, admin.access(), null, false), 200)).path("items");
            assertThat(listing.size()).isEqualTo(1);
            assertThat(listing.get(0).path("loginId").asText()).isEqualTo(login);
            assertThat(listing.get(0).path("job").path("id").asText()).isEqualTo(id);
            expect(request("POST", root + "/" + id + "/cancel", null, bearer, null, false), 403);
            expect(request("POST", root + "/" + id + "/cancel", null, admin.access(), null, false), 204);
            expect(request("POST", root + "/" + id + "/cancel", null, admin.access(), null, false), 409);
            var cancelled = body(expect(request("GET", "/jobs/" + id, null, bearer, null, false), 200));
            assertThat(cancelled.path("status").asText()).isEqualTo("CANCELLED");
            var retry = body(expect(request("POST", root + "/" + id + "/retry", null, admin.access(), null, false), 202));
            retried = retry.path("id").asText();
            assertThat(retried).isNotEqualTo(id);
            assertThat(jdbc.queryForList("select action from tb_audit_log where user_id = ? and action like 'VIDEO_JOB_%' order by log_id",
                    String.class, UUID.fromString(owner))).containsExactly("VIDEO_JOB_CANCELLED", "VIDEO_JOB_RETRIED");
            connection.rollback();
        }
        awaitJob(retried, bearer);
        expect(request("POST", "/videos/" + retried + "/ticket", null, admin.access(), null, false), 404);
    }

    @Test
    void rendersMultipleVerticalShortsAndDownloadsAnAuthorizedZip() throws Exception {
        String root = "/admin/shorts/projects";
        String projectId = body(expect(request("POST", root, Map.of("title", "숏폼 두 개", "rightsConfirmed", true),
                admin.access(), null, false), 201)).path("id").asText();
        String base = root + "/" + projectId;
        expect(http.send(upload(base + "/source", shortsMovie(), admin.access()), HttpResponse.BodyHandlers.ofString()), 201);
        var cuts = body(expect(request("POST", base + "/suggest", Map.of("seconds", 30), admin.access(), null, false), 200));
        assertThat(cuts.size()).isEqualTo(2);
        assertThat(cuts.get(0).path("start").asInt()).isZero();
        assertThat(cuts.get(1).path("start").asInt()).isEqualTo(320);
        var settings = Map.of("aspect", "PORTRAIT", "quality", "HD", "fit", "CROP");
        var invalid = Map.of("settings", settings, "cuts", List.of(Map.of("start", 400, "length", 300, "caption", "")));
        expect(request("POST", base + "/clips", invalid, admin.access(), null, false), 400);
        var queued = body(expect(request("POST", base + "/clips", Map.of("settings", settings, "cuts", cuts),
                admin.access(), null, false), 202));
        assertThat(queued.size()).isEqualTo(2);
        var ids = List.of(queued.get(0).path("id").asText(), queued.get(1).path("id").asText());
        for (String id : ids) expect(request("GET", "/jobs/" + id, null, admin.access(), null, false), 404);

        boolean done = false;
        for (int attempt = 0; attempt < 180; attempt++) {
            var detail = body(expect(request("GET", base, null, admin.access(), null, false), 200));
            var states = StreamSupport.stream(detail.path("clips").spliterator(), false)
                    .map(job -> job.path("status").asText()).toList();
            assertThat(states).doesNotContain("FAILED");
            if (states.equals(List.of("COMPLETED", "COMPLETED"))) {
                done = true;
                break;
            }
            Thread.sleep(250);
        }
        assertThat(done).isTrue();
        var edit = body(expect(request("GET", base + "/clips/" + ids.getFirst() + "/edit", null, admin.access(), null, false), 200));
        assertThat(edit.path("cut").path("length").asInt()).isEqualTo(300);
        for (String clip : ids) {
            var video = inspectOutput(downloadVideo(clip, admin.access()));
            assertThat(video.path("streams").get(0).path("width").asInt()).isEqualTo(720);
            assertThat(video.path("streams").get(0).path("height").asInt()).isEqualTo(1280);
            assertThat(video.path("format").path("duration").asDouble())
                    .isCloseTo(30, org.assertj.core.data.Offset.offset(0.05));
        }

        String memberLogin = newLogin();
        approved(memberLogin);
        String member = signIn(memberLogin, USER_PASSWORD).access();
        expect(request("GET", "/videos/" + ids.getFirst() + "/download", null, member, null, false), 404);
        String archive = base + "/archive/" + ids.getFirst() + "?clips=" + ids.get(0) + "&clips=" + ids.get(1);
        expect(request("GET", archive, null, null, null, false), 401);
        var granted = expect(request("POST", base + "/archive-ticket", Map.of("clips", ids), admin.access(), null, false), 204);
        String ticket = cookie(granted, "moment_shorts_archive");
        var download = http.send(HttpRequest.newBuilder(uri(archive)).header("Cookie", ticket).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray());
        assertThat(download.statusCode()).isEqualTo(200);
        assertThat(download.headers().firstValue("Content-Type").orElseThrow()).startsWith("application/zip");
        try (var zip = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(download.body()))) {
            assertThat(zip.getNextEntry().getName()).isEqualTo("short-01.mp4");
            assertThat(zip.readAllBytes()).isNotEmpty();
            assertThat(zip.getNextEntry().getName()).isEqualTo("short-02.mp4");
            assertThat(zip.readAllBytes()).isNotEmpty();
            assertThat(zip.getNextEntry()).isNull();
        }
    }

    private static byte[] shortsMovie() throws Exception {
        var file = java.nio.file.Files.createTempFile(TEST_STORAGE, "shorts-source-", ".mp4");
        var process = new ProcessBuilder("ffmpeg", "-nostdin", "-loglevel", "error", "-y",
                "-f", "lavfi", "-i", "color=c=green:size=160x120:rate=15",
                "-t", "62", "-c:v", "libx264", "-threads", "2", file.toString())
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        assertThat(process.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        assertThat(process.exitValue()).isZero();
        return java.nio.file.Files.readAllBytes(file);
    }

    @org.junit.jupiter.api.AfterAll
    void stopAiServer() {
        if (aiServer != null) aiServer.stop(0);
    }

    @Test
    void automaticRenderingUsesPhotoCountVideoDurationAndTheMemberCap() throws Exception {
        String login = newLogin();
        String id = approved(login);
        String token = signIn(login, USER_PASSWORD).access();
        String base = project(token, "길이 자동 결정");
        var empty = body(expect(request("GET", base + "/render-estimate", null, token, null, false), 200));
        assertThat(empty.path("durationMs").asInt(-1)).isZero();
        expect(request("GET", base + "/render-estimate", null, admin.access(), null, false), 404);
        storedSource(base, photo(0xff889922), token);
        storedSource(base, movie("mp4"), token);
        var estimate = body(expect(request("GET", base + "/render-estimate", null, token, null, false), 200));
        assertThat(estimate.path("durationMs").asInt()).isEqualTo(5000);
        assertThat(estimate.path("capped").asBoolean()).isFalse();
        var inputs = Map.of("aspect", "PORTRAIT");
        var queued = body(expect(request("POST", base + "/render", inputs, token, null, false), 202));
        assertThat(queued.path("durationMs").asInt()).isEqualTo(5000);
        String job = queued.path("id").asText();
        awaitJob(job, token);
        var video = inspectOutput(downloadVideo(job, token));
        assertThat(video.path("format").path("duration").asDouble())
                .isCloseTo(5.0, org.assertj.core.data.Offset.offset(0.05));
        expect(request("PUT", "/admin/users/" + id + "/quota", Map.of("maxDurationSeconds", 4), admin.access(), null, false), 200);
        var limited = body(expect(request("GET", base + "/render-estimate", null, token, null, false), 200));
        assertThat(limited.path("durationMs").asInt()).isEqualTo(4000);
        assertThat(limited.path("capped").asBoolean()).isTrue();
        var capped = body(expect(request("POST", base + "/render", inputs, token, null, false), 202));
        assertThat(capped.path("durationMs").asInt()).isEqualTo(4000);
        awaitJob(capped.path("id").asText(), token);
    }

    @Test
    void aiSuggestionsRequireConsentReserveMonthlyBudgetAndFallback() throws Exception {
        String base = project(admin.access(), "외부 전송에서 제외할 프로젝트 이름");
        var options = Map.of("style", "TRAVEL", "selection", "INCLUDE_ALL", "aspect", "PORTRAIT", "quality", "HD");
        String photoId = storedSource(base, photo(0xff112277), admin.access());
        String videoId = storedSource(base, highlightMovie(8), admin.access());
        var settings = new java.util.HashMap<String, Object>(options);
        settings.put("instruction", "차분하게");
        settings.put("consent", false);
        String path = base + "/edit-plan/suggest-ai";
        expect(request("POST", path, settings, admin.access(), null, false), 400);

        settings.put("consent", true);
        var unfunded = body(expect(request("POST", path, settings, admin.access(), null, false), 200));
        assertThat(unfunded.path("origin").asText()).isEqualTo("TEMPLATE");
        assertThat(AI_REQUEST.get()).isNull();

        var template = body(expect(request("POST", base + "/edit-plan/suggest-template", options, admin.access(), null, false), 200));
        AI_RESPONSE.set(json.writeValueAsString(Map.of("status", "completed", "usage", Map.of("input_tokens", 40, "output_tokens", 75),
                "output", List.of(Map.of("type", "message", "content", List.of(Map.of("type", "output_text", "text", template.toString())))))));
        jdbc.update("update tb_service_settings set monthly_ai_budget_krw = 400");
        try {
            settings.put("includeFrames", true);
            expect(request("POST", path, settings, admin.access(), null, false), 400);
            assertThat(AI_REQUEST.get()).isNull();
            settings.put("includeFrames", false);
            var suggestion = body(expect(request("POST", path, settings, admin.access(), null, false), 200));
            assertThat(suggestion.path("origin").asText()).isEqualTo("OPENAI");
            assertThat(suggestion.path("suggestion").path("durationMs").asInt()).isEqualTo(27000);
            assertThat(suggestion.path("analyzedFrames").asInt(-1)).isZero();
            var payload = json.readTree(AI_REQUEST.get());
            assertThat(payload.path("store").asBoolean()).isFalse();
            assertThat(payload.path("text").path("format").path("strict").asBoolean()).isTrue();
            assertThat(payload.path("input").asText()).contains("차분하게").doesNotContain("외부 전송에서 제외할 프로젝트 이름");
            assertThat(jdbc.queryForObject("select output_tokens from tb_ai_edit_reservation where input_tokens = 40",
                    Integer.class)).isEqualTo(75);

            settings.put("includeFrames", true);
            settings.put("frameConsent", true);
            settings.put("selection", "CURATED");
            var curated = (com.fasterxml.jackson.databind.node.ObjectNode) template.deepCopy();
            curated.put("selection", "CURATED").put("durationMs", 3000);
            var curatedPlan = (com.fasterxml.jackson.databind.node.ObjectNode) curated.path("plan");
            var chosen = json.createArrayNode();
            for (var scene : template.path("plan").path("scenes")) {
                if (scene.path("sourceId").asText().equals(videoId)) {
                    var highlight = (com.fasterxml.jackson.databind.node.ObjectNode) scene.deepCopy();
                    chosen.add(highlight.put("start", 160).put("length", 30));
                }
            }
            curatedPlan.set("scenes", chosen);
            curated.putArray("omissions").addObject().put("sourceId", photoId).put("reason", "요청에 더 어울리는 영상 선택");
            AI_RESPONSE.set(json.writeValueAsString(Map.of("status", "completed",
                    "output", List.of(Map.of("type", "message", "content", List.of(Map.of("type", "output_text", "text", curated.toString())))))));
            var visual = body(expect(request("POST", path, settings, admin.access(), null, false), 200));
            assertThat(visual.path("origin").asText()).isEqualTo("OPENAI");
            assertThat(visual.path("analyzedFrames").asInt()).isEqualTo(3);
            assertThat(visual.path("suggestion").path("durationMs").asInt()).isEqualTo(3000);
            assertThat(visual.path("suggestion").path("omissions").path(0).path("sourceId").asText()).isEqualTo(photoId);
            var content = json.readTree(AI_REQUEST.get()).path("input").path(0).path("content");
            assertThat(visual.path("suggestion").path("plan").path("scenes").path(0).path("start").asInt()).isEqualTo(160);
            assertThat(content.size()).isEqualTo(7);
            assertThat(content.path(1).path("text").asText()).isEqualTo("Next image: sourceId=" + photoId + ", timeMs=0");
            assertThat(content.path(3).path("text").asText()).isEqualTo("Next image: sourceId=" + videoId + ", timeMs=2400");
            assertThat(content.path(5).path("text").asText()).isEqualTo("Next image: sourceId=" + videoId + ", timeMs=16800");
            for (int index : List.of(2, 4, 6)) {
                assertThat(content.path(index).path("type").asText()).isEqualTo("input_image");
                var imageUrl = content.path(index).path("image_url").asText();
                String prefix = "data:image/jpeg;base64,";
                assertThat(imageUrl).startsWith(prefix);
                byte[] jpeg = Base64.getDecoder().decode(imageUrl.substring(prefix.length()));
                var image = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(jpeg));
                assertThat(image).isNotNull();
                assertThat(Math.max(image.getWidth(), image.getHeight())).isLessThanOrEqualTo(384);
            }

            for (int i = 0; i < 6; i++) {
                String extraPhoto = storedSource(base, photo(0xff44aa01 + i), admin.access());
                ((com.fasterxml.jackson.databind.node.ArrayNode) curated.path("omissions")).addObject()
                        .put("sourceId", extraPhoto).put("reason", "선택한 동영상에 집중");
            }
            AI_RESPONSE.set(json.writeValueAsString(Map.of("status", "completed",
                    "output", List.of(Map.of("type", "message", "content", List.of(Map.of("type", "output_text", "text", curated.toString())))))));
            var limitedFrames = body(expect(request("POST", path, settings, admin.access(), null, false), 200));
            assertThat(limitedFrames.path("origin").asText()).isEqualTo("OPENAI");
            assertThat(limitedFrames.path("analyzedFrames").asInt()).isEqualTo(8);
            var limitedContent = json.readTree(AI_REQUEST.get()).path("input").path(0).path("content");
            assertThat(limitedContent.size()).isEqualTo(17);
            assertThat(limitedContent.toString()).contains("sourceId=" + videoId + ", timeMs=2400")
                    .doesNotContain("sourceId=" + videoId + ", timeMs=12000");

            settings.put("includeFrames", false);
            AI_RESPONSE.set(null);
            var unavailable = body(expect(request("POST", path, settings, admin.access(), null, false), 200));
            assertThat(unavailable.path("origin").asText()).isEqualTo("TEMPLATE");
            AI_REQUEST.set(null);
            var exhausted = body(expect(request("POST", path, settings, admin.access(), null, false), 200));
            assertThat(exhausted.path("reason").asText()).contains("예산");
            assertThat(AI_REQUEST.get()).isNull();
        } finally {
            jdbc.update("update tb_service_settings set monthly_ai_budget_krw = 0");
        }
    }

    @Test
    void templateSuggestionUsesProjectSourcesAndAppliesTheMemberDurationLimit() throws Exception {
        String login = newLogin();
        String owner = approved(login);
        String token = signIn(login, USER_PASSWORD).access();
        expect(request("PUT", "/admin/users/" + owner + "/quota", Map.of("maxDurationSeconds", 2),
                admin.access(), null, false), 200);
        String base = project(token, "템플릿 제안");
        var input = new java.util.HashMap<String, Object>(Map.of("style", "TRAVEL", "selection", "INCLUDE_ALL",
                "quality", "FHD", "aspect", "PORTRAIT"));
        String endpoint = base + "/edit-plan/suggest-template";
        expect(request("POST", endpoint, input, token, null, false), 400);

        String first = storedSource(base, photo(0x226699), token);
        String second = storedSource(base, photo(0x116677), token);
        String third = storedSource(base, photo(0x669944), token);
        expect(request("POST", endpoint, input, admin.access(), null, false), 404);
        var suggested = body(expect(request("POST", endpoint, input, token, null, false), 200));
        assertThat(suggested.path("durationMs").asInt()).isEqualTo(2000);
        assertThat(suggested.path("plan").path("scenes").size()).isEqualTo(3);
        assertThat(suggested.path("plan").path("scenes").get(0).path("sourceId").asText()).isEqualTo(first);
        assertThat(suggested.path("plan").path("scenes").get(2).path("sourceId").asText()).isEqualTo(third);
        assertThat(suggested.path("plan").path("quality").asText()).isEqualTo("FHD");

        input.put("seconds", 3);
        expect(request("POST", endpoint, input, token, null, false), 400);
        input.remove("seconds");
        expect(request("PUT", "/admin/users/" + owner + "/quota", Map.of("maxDurationSeconds", 1),
                admin.access(), null, false), 200);
        input.put("selection", "CURATED");
        var curated = body(expect(request("POST", endpoint, input, token, null, false), 200));
        assertThat(curated.path("plan").path("scenes").get(0).path("sourceId").asText()).isEqualTo(second);
        assertThat(curated.path("omissions").size()).isEqualTo(2);
        var editor = body(expect(request("GET", base + "/edit-plan", null, token, null, false), 200));
        assertThat(editor.path("plan").isNull()).isTrue();
    }

    @Test
    void validatesStructuredAiSuggestionsWithoutSavingOrRendering() throws Exception {
        String login = newLogin();
        String memberId = approved(login);
        String token = signIn(login, USER_PASSWORD).access();
        expect(request("PUT", "/admin/users/" + memberId + "/quota",
                Map.of("maxDurationSeconds", 2), admin.access(), null, false), 200);
        String base = project(token, "AI 편집 검증");
        String first = storedSource(base, photo(0x226699), token);
        String second = storedSource(base, photo(0x996622), token);
        String foreign = storedSource(project(admin.access(), "관리자 원본"), photo(0x11ffaa), admin.access());
        String path = base + "/edit-plan/validate-suggestion";

        var scene = scene(first, 15);
        var plan = editPlan(List.of(scene));
        var suggestion = new java.util.HashMap<>(Map.of("title", "여행 영상", "theme", "여행", "durationMs", 1500,
                "durationReason", "풍경을 보여 주는 장면입니다.", "selection", "CURATED", "plan", plan,
                "groups", List.of(Map.of("title", "도입", "firstScene", 1, "lastScene", 1)),
                "omissions", List.of(Map.of("sourceId", second, "reason", "유사한 장면입니다."))));
        var accepted = body(expect(request("POST", path, suggestion, token, null, false), 200));
        assertThat(accepted.path("plan").path("scenes").get(0).path("sourceId").asText()).isEqualTo(first);
        expect(request("POST", path, suggestion, admin.access(), null, false), 404);

        suggestion.put("selection", "INCLUDE_ALL");
        expect(request("POST", path, suggestion, token, null, false), 422);
        suggestion.put("selection", "CURATED");
        suggestion.put("durationMs", 1600);
        expect(request("POST", path, suggestion, token, null, false), 422);
        suggestion.put("durationMs", 2100);
        scene.put("length", 21);
        assertThat(body(expect(request("POST", path, suggestion, token, null, false), 422)).path("code").asText())
                .isEqualTo("VIDEO_DURATION_LIMIT");
        suggestion.put("durationMs", 1500);
        scene.put("length", 15);
        scene.put("sourceId", foreign);
        expect(request("POST", path, suggestion, token, null, false), 422);
        scene.put("sourceId", first);
        scene.put("length", "15");
        expect(request("POST", path, suggestion, token, null, false), 400);
        scene.put("length", 15);
        scene.put("unknown", "extra");
        expect(request("POST", path, suggestion, token, null, false), 400);
        scene.remove("unknown");
        scene.remove("start");
        expect(request("POST", path, suggestion, token, null, false), 400);

        var draft = body(expect(request("GET", base + "/edit-plan", null, token, null, false), 200));
        assertThat(draft.path("revision").asInt()).isZero();
        assertThat(body(expect(request("GET", base + "/jobs", null, token, null, false), 200)).isEmpty()).isTrue();
    }

    @Test
    void editsAndRendersMixedSourcesWithKoreanCaptionsAndAudio() throws Exception {
        String login = newLogin();
        approved(login);
        String token = signIn(login, USER_PASSWORD).access();
        String base = project(token, "상세 편집");
        String still;
        try (var fixture = getClass().getResourceAsStream("/fixtures/still.heic")) {
            still = storedSource(base, fixture.readAllBytes(), token);
        }
        String video = storedSource(base, movie("mov"), token);
        String otherProject = project(admin.access(), "다른 회원의 원본");
        String otherPhoto = storedSource(otherProject, photo(7), admin.access());
        expect(request("GET", base + "/edit-plan", null, admin.access(), null, false), 404);
        expect(request("PUT", base + "/edit-plan", Map.of("revision", 0, "plan", editPlan(List.of(scene(otherPhoto, 10)))),
                token, null, false), 422);
        var trimmed = scene(video, 11);
        trimmed.put("start", 5);
        trimmed.put("motion", "STILL");
        var plan = editPlan(List.of(trimmed, scene(still, 22)));
        var saved = body(expect(request("PUT", base + "/edit-plan", Map.of("revision", 0, "plan", plan),
                token, null, false), 200));
        assertThat(saved.path("revision").asInt()).isEqualTo(1);
        assertThat(saved.path("sources").size()).isEqualTo(2);
        assertThat(saved.path("plan").path("scenes").get(0).path("sourceId").asText()).isEqualTo(video);
        expect(request("PUT", base + "/edit-plan", Map.of("revision", 0, "plan", plan), token, null, false), 409);
        var edited = body(expect(request("POST", base + "/render-edit", Map.of("revision", 1), token, null, false), 202));
        String id = edited.path("id").asText();
        expect(request("PUT", base + "/edit-plan", Map.of("revision", 1, "plan", editPlan(List.of(scene(still, 10)))),
                token, null, false), 200);
        var completed = awaitJob(id, token);
        assertThat(completed.path("durationMs").asInt()).isEqualTo(3300);
        assertThat(completed.path("processedPhotos").asInt()).isEqualTo(2);
        var output = downloadVideo(id, token);
        var metadata = inspectOutput(output);
        var stream = metadata.path("streams").get(0);
        assertThat(stream.path("codec_name").asText()).isEqualTo("h264");
        assertThat(stream.path("width").asInt()).isEqualTo(1080);
        assertThat(stream.path("height").asInt()).isEqualTo(1920);
        assertThat(stream.path("nb_frames").asInt()).isEqualTo(99);
        assertThat(metadata.path("streams").get(1).path("codec_name").asText()).isEqualTo("aac");
        assertThat(metadata.path("format").path("duration").asDouble())
                .isCloseTo(3.3, org.assertj.core.data.Offset.offset(0.05));
        var frame = java.nio.file.Files.createTempFile(TEST_STORAGE, "caption-", ".png");
        var image = new ProcessBuilder("ffmpeg", "-v", "error", "-y", "-ss", "0.5", "-i", output.toString(),
                "-frames:v", "1", "-threads", "1", frame.toString()).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        assertThat(image.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        assertThat(image.exitValue()).isZero();
        var pixels = javax.imageio.ImageIO.read(frame.toFile());
        int subtitlePixels = 0;
        for (int y = 1460; y < 1770; y++) {
            for (int x = 0; x < pixels.getWidth(); x++) {
                int rgb = pixels.getRGB(x, y);
                if ((rgb & 255) > 230 && ((rgb >> 8) & 255) > 230 && ((rgb >> 16) & 255) > 230) subtitlePixels++;
            }
        }
        assertThat(subtitlePixels).isGreaterThan(100);

        // A still scene has no source audio. This interval must contain the selected soundtrack.
        var audio = new ProcessBuilder("ffmpeg", "-v", "error", "-ss", "1.8", "-i", output.toString(),
                "-t", "0.2", "-vn", "-ac", "1", "-ar", "8000", "-f", "s16le", "-")
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        byte[] samples = audio.getInputStream().readNBytes(3200);
        assertThat(audio.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        assertThat(audio.exitValue()).isZero();
        var pcm = java.nio.ByteBuffer.wrap(samples).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        int maxVolume = 0;
        while (pcm.remaining() >= 2) maxVolume = Math.max(maxVolume, Math.abs((int) pcm.getShort()));
        assertThat(maxVolume).isGreaterThan(100);
    }

    @Test
    void rendersAdministratorEditBeyondMemberDurationLimit() throws Exception {
        String login = newLogin();
        approved(login);
        String member = signIn(login, USER_PASSWORD).access();
        String memberProject = project(member, "시간 한도");
        String adminProject = project(admin.access(), "관리자 장시간");
        var still = photo(0x2255aa);
        var memberPlan = editPlan(List.of(scene(storedSource(memberProject, still, member), 610)));
        expect(request("PUT", memberProject + "/edit-plan", Map.of("revision", 0, "plan", memberPlan),
                member, null, false), 200);
        expect(request("POST", memberProject + "/render-edit", Map.of("revision", 1), member, null, false), 422);
        var longScene = scene(storedSource(adminProject, still, admin.access()), 610);
        longScene.put("caption", "");
        longScene.put("motion", "STILL");
        longScene.put("tone", "ORIGINAL");
        longScene.put("transition", "CUT");
        var adminPlan = editPlan(List.of(longScene));
        adminPlan.put("quality", "HD");
        adminPlan.put("fit", "FIT");
        adminPlan.put("music", "NONE");
        expect(request("PUT", adminProject + "/edit-plan", Map.of("revision", 0, "plan", adminPlan),
                admin.access(), null, false), 200);
        var job = body(expect(request("POST", adminProject + "/render-edit", Map.of("revision", 1),
                admin.access(), null, false), 202));
        String id = job.path("id").asText();
        awaitJob(id, admin.access());
        var metadata = inspectOutput(downloadVideo(id, admin.access()));
        assertThat(metadata.path("format").path("duration").asDouble())
                .isCloseTo(61, org.assertj.core.data.Offset.offset(0.05));
    }

    private String project(String token, String title) throws Exception {
        String id = body(expect(request("POST", "/projects", Map.of("title", title), token, null, false), 201))
                .path("id").asText();
        return "/projects/" + id;
    }

    private String storedSource(String project, byte[] bytes, String token) throws Exception {
        return body(expect(http.send(upload(project + "/media", bytes, token), HttpResponse.BodyHandlers.ofString()), 201))
                .path("id").asText();
    }

    private static java.util.Map<String, Object> scene(String id, int length) {
        return new java.util.HashMap<>(Map.of("sourceId", id, "start", 0, "length", length,
                "caption", "여행 기록 100% \n두 번째 줄", "tone", "WARM", "motion", "ZOOM_IN", "transition", "FADE"));
    }

    private static java.util.Map<String, Object> editPlan(List<?> scenes) {
        return new java.util.HashMap<>(Map.of("quality", "FHD", "aspect", "PORTRAIT", "fit", "BLUR", "music", "AMBIENT",
                "musicVolume", 25, "originalVolume", 65, "scenes", scenes));
    }

    private JsonNode awaitJob(String id, String token) throws Exception {
        JsonNode job;
        for (int attempts = 0; attempts < 160; attempts++) {
            job = body(expect(request("GET", "/jobs/" + id, null, token, null, false), 200));
            String status = job.path("status").asText();
            if (List.of("COMPLETED", "FAILED", "CANCELLED").contains(status)) {
                assertThat(status).as("job error: %s", job.path("errorCode").asText()).isEqualTo("COMPLETED");
                return job;
            }
            Thread.sleep(250);
        }
        throw new AssertionError("Video renderer did not finish within 40 seconds");
    }

    private java.nio.file.Path downloadVideo(String id, String token) throws Exception {
        var download = http.send(HttpRequest.newBuilder(uri("/videos/" + id + "/download"))
                .header("Authorization", "Bearer " + token).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
        assertThat(download.statusCode()).isEqualTo(200);
        var file = java.nio.file.Files.createTempFile(TEST_STORAGE, "edited-", ".mp4");
        java.nio.file.Files.write(file, download.body());
        return file;
    }

    private static void assertFrameColor(java.nio.file.Path file, String time, boolean red) throws Exception {
        var process = new ProcessBuilder("ffmpeg", "-nostdin", "-v", "error", "-ss", time, "-i", file.toString(),
                "-vf", "crop=2:2", "-frames:v", "1", "-threads", "1", "-pix_fmt", "rgb24", "-f", "rawvideo", "pipe:1")
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        assertThat(process.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        assertThat(process.exitValue()).isZero();
        byte[] rgb = process.getInputStream().readAllBytes();
        assertThat(rgb).hasSize(12);
        int dominant = (red ? rgb[0] : rgb[2]) & 255;
        int other = (red ? rgb[2] : rgb[0]) & 255;
        assertThat(dominant - other).isGreaterThan(100);
    }

    private JsonNode inspectOutput(java.nio.file.Path file) throws Exception {
        var process = new ProcessBuilder("ffprobe", "-v", "error", "-show_entries",
                "stream=codec_name,width,height,nb_frames:format=duration", "-of", "json", file.toString())
                .redirectErrorStream(true).start();
        assertThat(process.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        assertThat(process.exitValue()).isZero();
        return json.readTree(process.getInputStream().readAllBytes());
    }

    @Test
    void savesOutputAndTemplateWithoutScenesButRejectsRenderingEmptyDraft() throws Exception {
        String token = admin.access();
        String base = project(token, "출력 설정 저장");
        var plan = editPlan(List.of());
        String editPath = base + "/edit-plan";
        var saved = body(expect(request("PUT", editPath, Map.of("revision", 0, "plan", plan, "template", "TRAVEL"),
                token, null, false), 200));
        assertThat(saved.path("revision").asInt()).isEqualTo(1);
        assertThat(saved.path("template").asText()).isEqualTo("TRAVEL");
        assertThat(saved.path("plan").path("scenes").isEmpty()).isTrue();
        var reloaded = body(expect(request("GET", editPath, null, token, null, false), 200));
        assertThat(reloaded.path("template").asText()).isEqualTo("TRAVEL");
        assertThat(reloaded.path("plan").path("quality").asText()).isEqualTo("FHD");
        assertThat(reloaded.path("plan").path("aspect").asText()).isEqualTo("PORTRAIT");
        storedSource(base, photo(0xff002299), token);
        expect(request("POST", base + "/render-edit", Map.of("revision", 1), token, null, false), 400);
    }

    @Test
    void rendersTwoPhotosToAnOwnedStreamableMp4() throws Exception {
        String login = newLogin();
        String member = approved(login);
        String token = signIn(login, USER_PASSWORD).access();
        String project = body(expect(request("POST", "/projects", Map.of("title", "렌더 테스트"), token, null, false), 201))
                .path("id").asText();
        String base = "/projects/" + project;
        var settings = Map.of("aspect", "PORTRAIT");
        expect(request("POST", base + "/render", settings, token, null, false), 400);
        for (int color : List.of(0xffdd6600, 0xff0066dd)) {
            expect(http.send(upload(base + "/media", photo(color), token), HttpResponse.BodyHandlers.ofString()), 201);
        }
        expect(request("POST", base + "/render", Map.of("seconds", 3, "aspect", "PORTRAIT"), token, null, false), 400);
        expect(request("PUT", "/admin/users/" + member + "/quota", Map.of("maxDurationSeconds", 4, "dailyRenders", 1),
                admin.access(), null, false), 200);
        var job = body(expect(request("POST", base + "/render", settings, token, null, false), 202));
        String id = job.path("id").asText();
        expect(request("GET", "/jobs/" + id, null, admin.access(), null, false), 404);
        for (int attempts = 0; attempts < 80; attempts++) {
            job = body(expect(request("GET", "/jobs/" + id, null, token, null, false), 200));
            if (List.of("COMPLETED", "FAILED", "CANCELLED").contains(job.path("status").asText())) break;
            Thread.sleep(250);
        }
        assertThat(job.path("status").asText()).as("job error: %s", job.path("errorCode").asText()).isEqualTo("COMPLETED");
        assertThat(job.path("processedPhotos").asInt()).isEqualTo(2);
        var over = body(expect(request("POST", base + "/render", settings, token, null, false), 422));
        assertThat(over.path("code").asText()).isEqualTo("VIDEO_RENDER_LIMIT");
        String video = "/videos/" + id;
        expect(request("GET", video + "/preview", null, null, null, false), 401);
        expect(request("POST", video + "/ticket", null, admin.access(), null, false), 404);
        var ticket = expect(request("POST", video + "/ticket", null, token, null, false), 204);
        var ticketValue = cookie(ticket, "moment_video");
        var ranged = http.send(HttpRequest.newBuilder(uri(video + "/preview")).header("Cookie", ticketValue)
                .header("Range", "bytes=0-63").GET().build(), HttpResponse.BodyHandlers.ofByteArray());
        assertThat(ranged.statusCode()).isEqualTo(206);
        assertThat(ranged.body()).hasSize(64);
        var download = http.send(HttpRequest.newBuilder(uri(video + "/download")).header("Cookie", ticketValue)
                .GET().build(), HttpResponse.BodyHandlers.ofByteArray());
        assertThat(download.statusCode()).isEqualTo(200);
        assertThat(download.headers().firstValue("Content-Disposition").orElseThrow()).startsWith("attachment");
        var file = java.nio.file.Files.createTempFile(TEST_STORAGE, "download-", ".mp4");
        java.nio.file.Files.write(file, download.body());
        var ffprobe = new ProcessBuilder("ffprobe", "-v", "error", "-show_entries",
                "stream=codec_name,width,height,nb_frames:format=duration", "-of", "json", file.toString())
                .redirectErrorStream(true).start();
        assertThat(ffprobe.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        assertThat(ffprobe.exitValue()).isZero();
        var metadata = json.readTree(ffprobe.getInputStream().readAllBytes());
        var stream = metadata.path("streams").get(0);
        assertThat(stream.path("codec_name").asText()).isEqualTo("h264");
        assertThat(stream.path("width").asInt()).isEqualTo(1080);
        assertThat(stream.path("height").asInt()).isEqualTo(1920);
        assertThat(stream.path("nb_frames").asInt()).isEqualTo(120);
        assertThat(metadata.path("format").path("duration").asDouble()).isEqualTo(4.0);
        status(member, "SUSPENDED", "영상 세션 검증", 200);
        expect(request("GET", video + "/preview", null, null, ticketValue, false), 401);
    }

    private static byte[] photo(int color) throws IOException {
        var image = new java.awt.image.BufferedImage(128, 96, java.awt.image.BufferedImage.TYPE_INT_RGB);
        var draw = image.createGraphics();
        try {
            draw.setColor(new java.awt.Color(color));
            draw.fillRect(0, 0, 128, 96);
        } finally {
            draw.dispose();
        }
        var bytes = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "png", bytes);
        return bytes.toByteArray();
    }

    private HttpRequest upload(String path, byte[] bytes, String bearer) {
        return upload(path, bytes, bearer, "upload.png", true);
    }

    private HttpRequest upload(String path, byte[] bytes, String bearer, String name, boolean moderationConsent) {
        return HttpRequest.newBuilder(uri(path + "?name=" + name + "&moderationConsent=" + moderationConsent))
                .header("Authorization", "Bearer " + bearer)
                .header("Content-Type", "application/octet-stream").POST(HttpRequest.BodyPublishers.ofByteArray(bytes)).build();
    }

    private String approved(String login) throws Exception {
        expect(request("POST", "/auth/signup", signup(login), null, null, true), 201);
        String id = find(login).path("id").asText();
        status(id, "APPROVED", "", 200);
        return id;
    }

    private void status(String id, String status, String reason, int expected) throws Exception {
        expect(request("PATCH", "/admin/users/" + id + "/status", Map.of("status", status, "reason", reason),
                admin.access(), null, false), expected);
    }

    private JsonNode find(String login) throws Exception {
        var result = body(expect(request("GET", "/admin/users?search=" + login, null, admin.access(), null, false), 200));
        return StreamSupport.stream(result.path("items").spliterator(), false)
                .filter(item -> login.equals(item.path("loginId").asText())).findFirst().orElseThrow();
    }

    private boolean availability(String type, String value) throws Exception {
        return body(expect(request("GET", "/auth/availability?type=" + type + "&value=" + value, null, null, null, false), 200))
                .path("available").asBoolean();
    }

    private String newLogin() { return "test-" + UUID.randomUUID().toString().substring(0, 12); }

    private java.util.HashMap<String, Object> signup(String username) {
        return new java.util.HashMap<>(Map.of("loginId", username, "email", username + "@example.test",
                "password", USER_PASSWORD, "passwordConfirmation", USER_PASSWORD, "name", "테스트 회원",
                "termsAccepted", true, "privacyAccepted", true, "termsVersion", "2026-12-03"));
    }

    private Login signIn(String user, String password) throws Exception { return loginView(expect(login(user, password), 200)); }

    private HttpResponse<String> login(String user, String password) throws Exception {
        return request("POST", LOGIN, Map.of("loginId", user, "password", password), null, null, true);
    }

    private Login loginView(HttpResponse<String> response) throws Exception {
        JsonNode result = body(response);
        return new Login(result.path("accessToken").asText(), cookie(response, "moment_refresh"), result.path("user"));
    }

    private HttpResponse<String> request(String method, String path, Object data, String bearer, String cookie, boolean csrf) throws Exception {
        return http.send(csrfRequest(method, path, data, bearer, cookie, csrf), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest csrfRequest(String method, String path, Object data, String bearer, String cookie, boolean csrf) throws Exception {
        var builder = HttpRequest.newBuilder(uri(path));
        if (bearer != null) builder.header("Authorization", "Bearer " + bearer);
        if (csrf) {
            var response = expect(request("GET", "/auth/csrf", null, null, null, false), 200);
            builder.header("X-CSRF-TOKEN", body(response).path("csrfToken").asText());
            String csrfCookie = cookie(response, "XSRF-TOKEN");
            cookie = cookie == null ? csrfCookie : csrfCookie + "; " + cookie;
        }
        if (cookie != null) builder.header("Cookie", cookie);
        if (data != null) builder.header("Content-Type", "application/json");
        return builder.method(method, data == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(data))).build();
    }

    private URI uri(String path) { return URI.create("http://127.0.0.1:" + port + "/api/v1" + path); }

    private JsonNode body(HttpResponse<String> response) throws IOException { return json.readTree(response.body()); }

    private static String cookie(HttpResponse<String> response, String name) {
        return response.headers().allValues("Set-Cookie").stream().filter(value -> value.startsWith(name + "="))
                .map(value -> value.split(";", 2)[0]).findFirst().orElseThrow();
    }

    private static HttpResponse<String> expect(HttpResponse<String> response, int status) {
        assertThat(response.statusCode()).as("%s %s", response.request().method(), response.uri().getPath()).isEqualTo(status);
        return response;
    }
}
