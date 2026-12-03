ALTER TABLE tb_video_project ADD COLUMN kind varchar(8) NOT NULL DEFAULT 'PROJECT'
    CHECK (kind IN ('PROJECT','SHORTS'));
ALTER TABLE tb_video_project ADD COLUMN rights_confirmed_at timestamptz;
ALTER TABLE tb_video_project ADD CONSTRAINT ck_shorts_rights
    CHECK ((kind = 'SHORTS') = (rights_confirmed_at IS NOT NULL));
ALTER TABLE tb_project_photo DROP CONSTRAINT tb_project_photo_media_format;
ALTER TABLE tb_project_photo DROP CONSTRAINT tb_project_photo_media_metadata;
ALTER TABLE tb_project_photo ADD CONSTRAINT tb_project_photo_media_format
    CHECK (format IN ('jpeg','png','heic','mp4','mov','mkv','webm'));
ALTER TABLE tb_project_photo ADD CONSTRAINT tb_project_photo_media_metadata
    CHECK ((format IN ('mp4','mov','mkv','webm')) = (duration_ms IS NOT NULL) AND (NOT audio OR duration_ms IS NOT NULL));
