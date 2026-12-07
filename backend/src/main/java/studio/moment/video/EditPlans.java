package studio.moment.video;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import studio.moment.common.ApiError;

@Service
class EditPlans {
    enum Template { DIRECT, TRAVEL, HIGHLIGHTS, MONO }
    record Save(@Min(0) long revision, @NotNull @Valid EditPlan plan, Template template) {}
    record Revision(@Min(1) long revision) {}
    record Editor(long revision, EditPlan plan, List<EditPlan.Source> sources, Template template) {}
    private record Stored(long revision, EditPlan plan, Template template) {}

    private final JdbcTemplate jdbc;
    private final ProjectService projects;
    private final QuotaService quota;
    private final ObjectMapper json;

    EditPlans(JdbcTemplate jdbc, ProjectService projects, QuotaService quota, ObjectMapper json) {
        this.jdbc = jdbc;
        this.projects = projects;
        this.quota = quota;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public Editor read(UUID owner, UUID project) {
        projects.get(owner, project);
        var stored = stored(project);
        return new Editor(stored.revision(), stored.plan(), sources(project), stored.template());
    }

    @Transactional
    public Editor save(UUID owner, UUID project, Save request) {
        quota.lockPolicy(owner);
        projects.get(owner, project);
        var existing = stored(project);
        if (existing.revision() != request.revision()) throw conflict();
        var sources = sources(project);
        request.plan().validateSources(sources);
        long next = existing.revision() + 1;
        var template = request.template() == null ? existing.template() : request.template();
        jdbc.update("""
                insert into tb_project_edit_plan(project_id, revision, document, template) values (?, ?, cast(? as jsonb), ?)
                on conflict(project_id) do update set revision = excluded.revision, document = excluded.document,
                    template = excluded.template, updated_at = now()
                """, project, next, request.plan().encode(json), template.name());
        projects.touch(project);
        return new Editor(next, request.plan(), sources, template);
    }

    EditPlan requireRevision(UUID project, long revision) {
        var result = stored(project);
        if (result.revision() != revision || result.plan() == null) throw conflict();
        return result.plan();
    }

    List<EditPlan.Source> sources(UUID project) {
        return jdbc.query("""
                select id, label, format, duration_ms, audio from tb_project_photo where project_id = ?
                    and removed_at is null and expires_at > now() and not file_deleted order by sequence
                """, (r, n) -> new EditPlan.Source(r.getObject("id", UUID.class), r.getString("label"), r.getString("format"),
                r.getObject("duration_ms", Integer.class), r.getBoolean("audio")), project);
    }

    private Stored stored(UUID project) {
        return jdbc.query("""
                select revision, document::text, template from tb_project_edit_plan where project_id = ?
                """, (r, n) -> new Stored(r.getLong(1), EditPlan.decode(json, r.getString(2)), Template.valueOf(r.getString(3))), project)
                .stream().findFirst().orElse(new Stored(0, null, Template.DIRECT));
    }

    private static ApiError conflict() {
        return new ApiError(409, "EDIT_REVISION_CONFLICT", "다른 변경이 저장되었습니다. 화면을 새로고침해 주세요.");
    }
}
