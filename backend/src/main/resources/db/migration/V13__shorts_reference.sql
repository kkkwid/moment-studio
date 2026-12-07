CREATE TABLE tb_shorts_reference (
    project_id uuid PRIMARY KEY REFERENCES tb_video_project(id),
    platform varchar(12) NOT NULL CHECK (platform IN ('YOUTUBE','NAVER')),
    url text NOT NULL
);
