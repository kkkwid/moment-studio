package studio.moment.user;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountRepository extends JpaRepository<Account, UUID> {
    boolean existsByLoginId(String loginId);
    boolean existsByEmail(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.loginId = :login")
    Optional<Account> lockByLogin(@Param("login") String login);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id = :id")
    Optional<Account> lockById(@Param("id") UUID id);

    @Query("select count(a) from Account a where :role member of a.roles")
    long countWithRole(@Param("role") Role role);

    @Query("select count(a) from Account a where a.status = :status and :role member of a.roles")
    long countWithStatusAndRole(@Param("status") AccountStatus status, @Param("role") Role role);

    @Query("""
            select a from Account a
            where (:status is null or a.status = :status)
              and (:role is null or :role member of a.roles)
              and (lower(a.loginId) like :search escape '!' or lower(a.name) like :search escape '!'
                   or lower(a.email) like :search escape '!')
              and a.createdAt >= :from and a.createdAt < :until
            """)
    Page<Account> search(@Param("search") String search, @Param("status") AccountStatus status,
                         @Param("role") Role role, @Param("from") java.time.Instant from,
                         @Param("until") java.time.Instant until, Pageable pageable);

    long countByStatus(AccountStatus status);
}
