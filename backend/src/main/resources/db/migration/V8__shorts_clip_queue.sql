ALTER TABLE tb_video_job ADD COLUMN shorts boolean NOT NULL DEFAULT false;
ALTER TABLE tb_video_job ADD CONSTRAINT ck_shorts_edit_snapshot CHECK (NOT shorts OR edit_snapshot IS NOT NULL);
ALTER TABLE tb_video_job DROP CONSTRAINT tb_video_job_aspect_check;
ALTER TABLE tb_video_job ADD CONSTRAINT tb_video_job_aspect_check
    CHECK (aspect IN ('LANDSCAPE','PORTRAIT','SQUARE','SOCIAL'));
DROP INDEX ix_video_job_active;
CREATE UNIQUE INDEX ix_video_job_active ON tb_video_job(project_id)
    WHERE NOT shorts AND status IN ('QUEUED','RENDERING');
