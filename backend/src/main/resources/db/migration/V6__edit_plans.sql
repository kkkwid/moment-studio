CREATE TABLE tb_project_edit_plan (
    project_id uuid PRIMARY KEY REFERENCES tb_video_project(id),
    revision bigint NOT NULL CHECK (revision > 0),
    document jsonb NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now()
);
ALTER TABLE tb_video_job ADD COLUMN edit_snapshot jsonb;
ALTER TABLE tb_video_job ADD COLUMN duration_ms integer CHECK (duration_ms > 0);
ALTER TABLE tb_video_job ADD CONSTRAINT tb_video_job_edit_duration
    CHECK ((edit_snapshot IS NULL) = (duration_ms IS NULL));
