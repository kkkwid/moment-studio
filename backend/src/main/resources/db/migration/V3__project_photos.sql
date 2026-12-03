CREATE TABLE tb_project_photo (
    id uuid PRIMARY KEY,
    project_id uuid NOT NULL REFERENCES tb_video_project(id),
    label varchar(200) NOT NULL,
    bytes bigint NOT NULL CHECK (bytes > 0),
    sha256 char(64) NOT NULL,
    format varchar(4) NOT NULL CHECK (format IN ('jpeg', 'png')),
    sequence bigint GENERATED ALWAYS AS IDENTITY,
    created_at timestamptz NOT NULL DEFAULT now(),
    expires_at timestamptz NOT NULL,
    removed_at timestamptz,
    file_deleted boolean NOT NULL DEFAULT false
);
CREATE INDEX ix_project_photo_order ON tb_project_photo(project_id, sequence) WHERE removed_at IS NULL;
CREATE INDEX ix_project_photo_cleanup ON tb_project_photo(expires_at) WHERE NOT file_deleted;
