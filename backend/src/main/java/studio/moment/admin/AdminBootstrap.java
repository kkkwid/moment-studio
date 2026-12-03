package studio.moment.admin;

import java.time.Instant;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import studio.moment.auth.AccountInput;
import studio.moment.user.*;

@Service
class AdminBootstrap {
    private final AccountRepository accounts;
    private final PasswordEncoder passwords;
    private final JdbcTemplate jdbc;

    AdminBootstrap(AccountRepository accounts, PasswordEncoder passwords, JdbcTemplate jdbc) {
        this.accounts = accounts;
        this.passwords = passwords;
        this.jdbc = jdbc;
    }

    @Transactional
    public void initialize(BootstrapSettings settings) {
        if (!settings.enabled()) return;
        AdminService.lockAdministratorChanges(jdbc);
        if (accounts.countWithRole(Role.ROLE_ADMIN) > 0) return;
        if (!settings.loginId().matches(AccountInput.LOGIN_PATTERN)
                || settings.email().length() > 254 || !settings.email().matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) {
            throw new IllegalStateException("Initial administrator login ID and email are required");
        }
        AccountInput.requirePassword(settings.password());
        var login = AccountInput.canonical(settings.loginId());
        var email = AccountInput.canonical(settings.email());
        if (accounts.existsByLoginId(login) || accounts.existsByEmail(email)) {
            throw new IllegalStateException("Initial administrator login ID or email belongs to an existing account");
        }
        accounts.saveAndFlush(new Account(login, passwords.encode(settings.password()), "관리자", email, true, Instant.now()));
    }

    @Configuration(proxyBeanMethods = false)
    static class Startup {
        @Bean
        ApplicationRunner initializeAdministrator(AdminBootstrap bootstrap, BootstrapSettings settings) {
            return args -> bootstrap.initialize(settings);
        }
    }
}
