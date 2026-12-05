package studio.moment.video;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class AiEditBudget {
    private final JdbcTemplate jdbc;

    AiEditBudget(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional
    public UUID reserve(UUID owner, long estimate) {
        var month = LocalDate.now(ZoneId.of("Asia/Seoul")).withDayOfMonth(1);
        long budget = jdbc.queryForObject("select monthly_ai_budget_krw from tb_service_settings where id for update", Long.class);
        long reserved = jdbc.queryForObject(
                "select coalesce(sum(reserved_krw), 0) from tb_ai_edit_reservation where period = ?", Long.class, month);
        if (estimate <= 0 || estimate > budget - reserved) return null;
        UUID id = UUID.randomUUID();
        jdbc.update("insert into tb_ai_edit_reservation(id, owner_id, period, reserved_krw) values (?, ?, ?, ?)",
                id, owner, month, estimate);
        return id;
    }

    void recordTokens(UUID request, int input, int output) {
        jdbc.update("update tb_ai_edit_reservation set input_tokens = ?, output_tokens = ? where id = ?",
                input < 0 ? null : input, output < 0 ? null : output, request);
    }
}
