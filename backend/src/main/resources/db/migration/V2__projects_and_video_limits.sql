CREATE TABLE tb_video_project (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES tb_user(user_id),
    title varchar(100) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    deleted_at timestamptz
);
CREATE INDEX ix_video_project_owner ON tb_video_project(owner_id, updated_at DESC, id)
    WHERE deleted_at IS NULL;

CREATE TABLE tb_video_policy (
    id boolean PRIMARY KEY DEFAULT true CHECK (id),
    max_files integer NOT NULL CHECK (max_files > 0),
    max_upload_bytes bigint NOT NULL CHECK (max_upload_bytes > 0),
    max_duration_seconds integer NOT NULL CHECK (max_duration_seconds > 0),
    daily_renders integer NOT NULL CHECK (daily_renders > 0),
    monthly_renders integer NOT NULL CHECK (monthly_renders > 0),
    max_storage_bytes bigint NOT NULL CHECK (max_storage_bytes > 0)
);
INSERT INTO tb_video_policy VALUES (true, 50, 300000000, 60, 5, 30, 1000000000);

CREATE TABLE tb_video_quota (
    user_id uuid PRIMARY KEY REFERENCES tb_user(user_id),
    max_files integer CHECK (max_files > 0),
    max_upload_bytes bigint CHECK (max_upload_bytes > 0),
    max_duration_seconds integer CHECK (max_duration_seconds > 0),
    daily_renders integer CHECK (daily_renders > 0),
    monthly_renders integer CHECK (monthly_renders > 0),
    max_storage_bytes bigint CHECK (max_storage_bytes > 0)
);
