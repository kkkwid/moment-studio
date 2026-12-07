package studio.moment.video;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import studio.moment.common.ApiError;

@Service
class ShortsStudio {
    static final ProjectService.Kind KIND = ProjectService.Kind.SHORTS;
    static final int MAX_CLIPS = 20;
    private static final long MAX_ARCHIVE_BYTES = 1024L * 1024 * 1024;

    record Settings(@NotNull VideoJobs.Aspect aspect, @NotNull EditPlan.Quality quality, @NotNull EditPlan.Fit fit) {}
    record Suggest(@Min(1) @Max(MAX_CLIPS) Integer count, @Min(30) @Max(60) int seconds) {}
    record Cut(@Min(0) @Max(18000) int start, @Min(300) @Max(600) int length, @NotNull @Size(max = 200) String caption) {}
    record HighlightSuggestion(String mode, List<Cut> cuts) {}
    record Batch(@NotNull @Valid Settings settings, @NotEmpty @Size(max = MAX_CLIPS) List<@NotNull @Valid Cut> cuts) {}
    record ClipEdit(Settings settings, Cut cut) {}
    record Detail(ProjectService.Project project, MediaService.Photo source, List<VideoJobs.Job> clips,
                  ShortsLinks.Reference reference, ProjectService.ShortsWorkflow workflow) {}

    private final ProjectService projects;
    private final MediaService media;
    private final VideoJobs jobs;
    private final VideoFiles files;
    private final RepresentativeFrames frames;
    private final ShortsLinks links;

    ShortsStudio(ProjectService projects, MediaService media, VideoJobs jobs, VideoFiles files, RepresentativeFrames frames, ShortsLinks links) {
        this.projects = projects;
        this.media = media;
        this.jobs = jobs;
        this.files = files;
        this.frames = frames;
        this.links = links;
    }

    Detail detail(UUID owner, UUID project) {
        var entry = projects.get(owner, project, KIND);
        var sources = media.list(owner, project, 0, KIND).items();
        return new Detail(entry, sources.isEmpty() ? null : sources.getFirst(), jobs.list(owner, project, KIND),
                links.find(project), projects.shortsWorkflow(owner, project));
    }

    List<Cut> suggest(UUID owner, UUID project, Suggest request) {
        return evenlySpaced(source(owner, project).durationMs() / 100, request);
    }

    private static List<Cut> evenlySpaced(int duration, Suggest request) {
        int length = request.seconds() * 10;
        int capacity = duration / length;
        if (capacity == 0) throw ApiError.invalid("선택한 클립 길이가 원본 영상보다 깁니다.");
        int count = Math.min(capacity, request.count() == null ? 5 : request.count());
        int free = duration - count * length;
        var result = new ArrayList<Cut>();
        for (int n = 0; n < count; n++) {
            int start = count == 1 ? free / 2 : n * length + n * free / (count - 1);
            result.add(new Cut(start, length, ""));
        }
        return result;
    }

    HighlightSuggestion highlights(UUID owner, UUID project, Suggest request) {
        var source = source(owner, project);
        int duration = source.durationMs() / 100;
        var fallback = evenlySpaced(duration, request);
        int length = request.seconds() * 10;
        try {
            var anchors = frames.capture(List.of(new EditPlan.Source(source.id(), source.label(),
                    source.format(), source.durationMs(), source.audio())));
            if (anchors.size() < 2) return new HighlightSuggestion("EVEN", fallback);
            var cuts = new ArrayList<Cut>();
            for (var frame : anchors) {
                int start = Math.clamp(frame.timeMs() / 100 - length / 2, 0, duration - length);
                addDistinct(cuts, new Cut(start, length, ""), fallback.size());
            }
            for (var cut : fallback) addDistinct(cuts, cut, fallback.size());
            cuts.sort(java.util.Comparator.comparingInt(Cut::start));
            return new HighlightSuggestion("VISUAL", cuts);
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            return new HighlightSuggestion("EVEN", fallback);
        }
    }

    private static void addDistinct(List<Cut> cuts, Cut candidate, int limit) {
        if (cuts.size() < limit && cuts.stream().noneMatch(existing ->
                candidate.start() < existing.start() + existing.length()
                        && existing.start() < candidate.start() + candidate.length())) {
            cuts.add(candidate);
        }
    }

    @Transactional
    public List<VideoJobs.Job> render(UUID owner, UUID project, Batch request) {
        var source = source(owner, project);
        var format = request.settings();
        var edits = request.cuts().stream().map(cut -> {
            var scene = new EditPlan.Scene(source.id(), cut.start(), cut.length(), cut.caption(),
                    EditPlan.Tone.ORIGINAL, EditPlan.Motion.STILL, EditPlan.Transition.CUT);
            return new EditPlan(format.aspect(), format.quality(), format.fit(), EditPlan.Music.NONE, 0, 100, List.of(scene));
        }).toList();
        return jobs.enqueueShorts(owner, project, edits);
    }

    ClipEdit edit(UUID owner, UUID project, UUID clip) {
        requireClip(owner, project, clip);
        var plan = jobs.shortSnapshot(clip);
        var scene = plan.scenes().getFirst();
        return new ClipEdit(new Settings(plan.aspect(), plan.quality(), plan.fit()),
                new Cut(scene.start(), scene.length(), scene.caption()));
    }

    List<Path> archiveFiles(UUID owner, UUID project, List<UUID> clips) throws IOException {
        projects.get(owner, project, KIND);
        if (clips.isEmpty() || clips.size() > MAX_CLIPS || new HashSet<>(clips).size() != clips.size()) {
            throw ApiError.invalid("서로 다른 클립을 1개 이상 20개 이하로 선택해 주세요.");
        }
        var paths = new ArrayList<Path>();
        long total = 0;
        for (UUID clip : clips) {
            requireClip(owner, project, clip);
            var path = files.ownedFile(owner, clip);
            total += Files.size(path);
            if (total > MAX_ARCHIVE_BYTES) throw new ApiError(422, "SHORTS_ARCHIVE_LIMIT", "ZIP으로 받으려면 1 GiB 이하로 선택해 주세요.");
            paths.add(path);
        }
        return paths;
    }

    private void requireClip(UUID owner, UUID project, UUID clip) {
        if (!jobs.get(owner, clip, KIND).projectId().equals(project)) throw VideoJobs.jobMissing();
    }

    private MediaService.Photo source(UUID owner, UUID project) {
        var sources = media.list(owner, project, 0, KIND).items();
        if (sources.isEmpty()) throw new ApiError(422, "SHORTS_SOURCE_REQUIRED", "원본 동영상을 등록해 주세요.");
        return sources.getFirst();
    }
}
