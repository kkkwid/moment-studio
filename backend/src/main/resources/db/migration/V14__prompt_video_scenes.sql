ALTER TABLE tb_prompt_video
    ADD COLUMN target_seconds integer NOT NULL DEFAULT 8 CHECK (target_seconds IN (8, 30, 45, 60)),
    ADD COLUMN completed_scenes integer NOT NULL DEFAULT 0
        CHECK (completed_scenes >= 0 AND completed_scenes <= (target_seconds + 7) / 8),
    ADD COLUMN claim_token uuid,
    ADD COLUMN artifacts_pending boolean NOT NULL DEFAULT false;
UPDATE tb_prompt_video SET completed_scenes=1 WHERE status IN ('COMPLETED','EXPIRED');
ALTER TABLE tb_prompt_video DROP CONSTRAINT tb_prompt_video_status_check;
ALTER TABLE tb_prompt_video ADD CONSTRAINT tb_prompt_video_status_check
    CHECK (status IN ('QUEUED','SUBMITTING','GENERATING','ASSEMBLING','COMPLETED','FAILED','EXPIRED'));
DROP INDEX ix_prompt_video_active_owner;
CREATE UNIQUE INDEX ix_prompt_video_active_owner ON tb_prompt_video(owner_id)
    WHERE status IN ('QUEUED','SUBMITTING','GENERATING','ASSEMBLING');
DROP INDEX ix_prompt_video_queue;
CREATE INDEX ix_prompt_video_queue ON tb_prompt_video(next_at)
    WHERE status IN ('QUEUED','SUBMITTING','GENERATING','ASSEMBLING');
CREATE INDEX ix_prompt_video_artifacts ON tb_prompt_video(id) WHERE artifacts_pending;
