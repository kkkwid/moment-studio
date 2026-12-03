package studio.moment.admin;

import static studio.moment.user.AccountStatus.*;
import static studio.moment.user.Role.ROLE_ADMIN;
import static studio.moment.user.Role.ROLE_USER;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import studio.moment.auth.SessionStore;
import studio.moment.common.ApiError;
import studio.moment.user.*;

@Service
class AdminService {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    record Actor(UUID id, UUID session) {}
    record Members(List<AccountView> items, long total, int page, int totalPages) {}
    record Approval(long id, UUID adminId, AccountStatus previousStatus, AccountStatus newStatus,
                    String reason, Instant createdAt) {}

    private final AccountRepository accounts;
    private final SessionStore sessions;
    private final JdbcTemplate jdbc;

    AdminService(AccountRepository accounts, SessionStore sessions, JdbcTemplate jdbc) {
        this.accounts = accounts;
        this.sessions = sessions;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public Members members(String search, AccountStatus status, Role role, LocalDate from, LocalDate through, int page, int size) {
        var earliest = LocalDate.of(1900, 1, 1);
        var latest = LocalDate.of(2200, 1, 1);
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE || search.length() > 100
                || (from != null && (from.isBefore(earliest) || from.isAfter(latest)))
                || (through != null && (through.isBefore(earliest) || through.isAfter(latest)))
                || (from != null && through != null && through.isBefore(from))) {
            throw ApiError.invalid("검색 기간 및 페이지 조건을 확인해 주세요.");
        }
        var pattern = "%" + search.strip().toLowerCase(java.util.Locale.ROOT)
                .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        var start = (from == null ? earliest : from).atStartOfDay(SEOUL).toInstant();
        var end = (through == null ? latest : through).plusDays(1).atStartOfDay(SEOUL).toInstant();
        var result = accounts.search(pattern, status, role, start, end, PageRequest.of(page, size,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
        return new Members(result.map(Account::view).getContent(), result.getTotalElements(), page, result.getTotalPages());
    }

    @Transactional(readOnly = true)
    public Map<String, Long> dashboard() {
        return Map.of("total", accounts.count(), "pending", accounts.countByStatus(PENDING),
                "approved", accounts.countByStatus(APPROVED), "suspended", accounts.countByStatus(SUSPENDED));
    }

    @Transactional(readOnly = true)
    public AccountView member(UUID id) {
        return accounts.findById(id).orElseThrow(AdminService::missing).view();
    }

    @Transactional(readOnly = true)
    public List<Approval> approvalLogs(UUID id) {
        if (!accounts.existsById(id)) throw missing();
        return jdbc.query("""
                select log_id, admin_id, previous_status, new_status, reason, created_at
                from tb_user_approval_log where user_id = ? order by log_id desc limit 100
                """, (rs, row) -> new Approval(rs.getLong("log_id"), rs.getObject("admin_id", UUID.class),
                AccountStatus.valueOf(rs.getString("previous_status")), AccountStatus.valueOf(rs.getString("new_status")),
                rs.getString("reason"), rs.getTimestamp("created_at").toInstant()), id);
    }

    @Transactional
    public AccountView updateStatus(Actor actor, UUID id, AccountStatus next, String reason) {
        var now = Instant.now();
        var target = lockTarget(actor, id);
        var previous = target.status();
        boolean allowed = switch (previous) {
            case PENDING -> next == APPROVED || next == REJECTED;
            case APPROVED -> next == SUSPENDED;
            case SUSPENDED -> next == APPROVED;
            case REJECTED -> next == APPROVED;
            case WITHDRAWN -> false;
        };
        if (!allowed) throw new ApiError(409, "INVALID_STATUS_TRANSITION", "현재 상태에서 선택할 수 없는 변경입니다.");
        var cleanReason = reason == null || reason.isBlank() ? null : reason.strip();
        if ((next == REJECTED || next == SUSPENDED) && cleanReason == null) {
            throw ApiError.invalid("반려 또는 이용 정지 사유를 입력해 주세요.");
        }
        ensureAdministratorRemains(target, next != APPROVED);
        target.changeStatus(next, actor.id(), now);
        sessions.revokeAll(id, now);
        jdbc.update("""
                insert into tb_user_approval_log(user_id, admin_id, previous_status, new_status, reason, created_at)
                values (?, ?, ?, ?, ?, ?)
                """, id, actor.id(), previous.name(), next.name(), cleanReason, Timestamp.from(now));
        return target.view();
    }

    @Transactional
    public AccountView updateRoles(Actor actor, UUID id, Set<Role> roles) {
        if (!roles.contains(ROLE_USER)) throw ApiError.invalid("기본 회원 권한을 포함해 주세요.");
        var now = Instant.now();
        var target = lockTarget(actor, id);
        if (target.status() != APPROVED) throw ApiError.invalid("승인된 회원의 권한만 변경할 수 있습니다.");
        boolean administrator = roles.contains(ROLE_ADMIN);
        if (target.roles().contains(ROLE_ADMIN) == administrator) return target.view();

        ensureAdministratorRemains(target, !administrator);
        target.setAdministrator(administrator, now);
        sessions.revokeAll(id, now);
        jdbc.update("""
                insert into tb_audit_log(actor_id, user_id, action, details, created_at) values (?, ?, ?, ?, ?)
                """, actor.id(), id, "ROLE_CHANGED", administrator ? "ROLE_ADMIN_GRANTED" : "ROLE_ADMIN_REMOVED", Timestamp.from(now));
        return target.view();
    }

    static void lockAdministratorChanges(JdbcTemplate jdbc) {
        jdbc.execute("select pg_advisory_xact_lock(73610429)");
    }

    private Account lockTarget(Actor actor, UUID id) {
        lockAdministratorChanges(jdbc);
        var administrator = accounts.lockById(actor.id()).orElseThrow(ApiError::forbidden);
        if (!administrator.roles().contains(ROLE_ADMIN) || administrator.status() != APPROVED
                || administrator.passwordChangeRequired() || !sessions.isActive(actor.id(), actor.session(), Instant.now())) {
            throw ApiError.forbidden();
        }
        return actor.id().equals(id) ? administrator : accounts.lockById(id).orElseThrow(AdminService::missing);
    }

    private void ensureAdministratorRemains(Account target, boolean removingAccess) {
        if (removingAccess && target.status() == APPROVED && target.roles().contains(ROLE_ADMIN)
                && accounts.countWithStatusAndRole(APPROVED, ROLE_ADMIN) <= 1) {
            throw new ApiError(409, "LAST_ADMIN", "마지막 활성 관리자의 접근 권한은 변경할 수 없습니다.");
        }
    }

    private static ApiError missing() {
        return new ApiError(404, "USER_NOT_FOUND", "회원을 찾을 수 없습니다.");
    }
}
