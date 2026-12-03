CREATE TABLE tb_video_job (
    id uuid PRIMARY KEY,
    project_id uuid NOT NULL REFERENCES tb_video_project(id),
    status varchar(12) NOT NULL CHECK (status IN ('QUEUED','RENDERING','COMPLETED','FAILED','CANCELLED')),
    seconds integer NOT NULL CHECK (seconds > 0),
    aspect varchar(12) NOT NULL CHECK (aspect IN ('LANDSCAPE','PORTRAIT','SQUARE')),
    created_at timestamptz NOT NULL DEFAULT now(),
    started_at timestamptz,
    finished_at timestamptz,
    error_code varchar(40),
    processed_photos integer NOT NULL DEFAULT 0 CHECK (processed_photos >= 0),
    total_photos integer NOT NULL CHECK (total_photos > 0)
);
CREATE INDEX ix_video_job_history ON tb_video_job(project_id, created_at DESC);
CREATE INDEX ix_video_job_queue ON tb_video_job(created_at) WHERE status = 'QUEUED';
CREATE UNIQUE INDEX ix_video_job_active ON tb_video_job(project_id) WHERE status IN ('QUEUED','RENDERING');
CREATE TABLE tb_video_output (
    id uuid PRIMARY KEY REFERENCES tb_video_job(id),
    bytes bigint NOT NULL CHECK (bytes > 0),
    expires_at timestamptz NOT NULL,
    deleted_at timestamptz,
    file_deleted boolean NOT NULL DEFAULT false
);
CREATE INDEX ix_video_output_cleanup ON tb_video_output(expires_at) WHERE NOT file_deleted;

CREATE TABLE tb_video_ticket (
    token_hash char(64) PRIMARY KEY,
    video_id uuid NOT NULL REFERENCES tb_video_output(id),
    session_id uuid NOT NULL REFERENCES tb_auth_session(session_id) ON DELETE CASCADE,
    expires_at timestamptz NOT NULL
);
CREATE INDEX ix_video_ticket_expiry ON tb_video_ticket(expires_at);
