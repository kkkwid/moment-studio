package studio.moment.user;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "tb_user")
public class Account {
    @Id
    @Column(name = "user_id")
    private UUID id;
    private String loginId;
    private String passwordHash;
    @Column(name = "user_nm")
    private String name;
    private String email;
    @Enumerated(EnumType.STRING)
    @Column(name = "user_status")
    private AccountStatus status;
    @ElementCollection
    @CollectionTable(name = "tb_user_role", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "role_code")
    @Enumerated(EnumType.STRING)
    private Set<Role> roles = new HashSet<>();
    private boolean passwordChangeRequired;
    private UUID approvedBy;
    private Instant approvedAt;
    private Instant lastLoginAt;
    private Instant createdAt;
    private Instant withdrawnAt;
    private Instant updatedAt;

    protected Account() {}

    public Account(String loginId, String passwordHash, String name, String email, boolean administrator, Instant now) {
        id = UUID.randomUUID();
        this.loginId = loginId;
        this.passwordHash = passwordHash;
        this.name = name;
        this.email = email;
        status = administrator ? AccountStatus.APPROVED : AccountStatus.PENDING;
        roles.add(Role.ROLE_USER);
        if (administrator) {
            roles.add(Role.ROLE_ADMIN);
            approvedAt = now;
            passwordChangeRequired = true;
        }
        createdAt = now;
        updatedAt = now;
    }

    public UUID id() { return id; }
    public String loginId() { return loginId; }
    public String passwordHash() { return passwordHash; }
    public String email() { return email; }
    public AccountStatus status() { return status; }
    public Set<Role> roles() { return Set.copyOf(roles); }
    public boolean passwordChangeRequired() { return passwordChangeRequired; }

    public void changeStatus(AccountStatus next, UUID actor, Instant now) {
        status = next;
        updatedAt = now;
        if (next == AccountStatus.APPROVED) {
            approvedBy = actor;
            approvedAt = now;
        }
    }

    public void setAdministrator(boolean admin, Instant now) {
        if (admin) roles.add(Role.ROLE_ADMIN);
        else roles.remove(Role.ROLE_ADMIN);
        updatedAt = now;
    }

    public void changePassword(String encoded, Instant now) {
        passwordHash = encoded;
        passwordChangeRequired = false;
        updatedAt = now;
    }

    public void withdraw(String disabledPassword, Instant now) {
        var identifier = "~" + new java.math.BigInteger(id.toString().replace("-", ""), 16).toString(36);
        loginId = identifier;
        name = "탈퇴 회원";
        email = identifier;
        passwordHash = disabledPassword;
        status = AccountStatus.WITHDRAWN;
        roles.remove(Role.ROLE_ADMIN);
        passwordChangeRequired = false;
        lastLoginAt = null;
        withdrawnAt = now;
        updatedAt = now;
    }

    public void noteLogin(Instant now) {
        lastLoginAt = now;
        updatedAt = now;
    }

    public AccountView view() {
        return new AccountView(id, loginId, name, email, status, roles(), passwordChangeRequired,
                createdAt, approvedAt, lastLoginAt);
    }
}
