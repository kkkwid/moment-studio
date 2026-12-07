CREATE TABLE tb_media_review (
    id uuid PRIMARY KEY,
    project_id uuid NOT NULL REFERENCES tb_video_project(id),
    owner_id uuid NOT NULL REFERENCES tb_user(user_id),
    sha256 char(64) NOT NULL,
    category text NOT NULL,
    status text NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'USED')),
    created_at timestamptz NOT NULL DEFAULT now(),
    reviewer_id uuid REFERENCES tb_user(user_id),
    reviewed_at timestamptz,
    reason varchar(300),
    UNIQUE (project_id, owner_id, sha256)
);
CREATE INDEX ix_media_review_recent ON tb_media_review(created_at DESC, id);
