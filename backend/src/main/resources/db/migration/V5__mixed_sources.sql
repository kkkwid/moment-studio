ALTER TABLE tb_project_photo DROP CONSTRAINT tb_project_photo_format_check;
ALTER TABLE tb_project_photo ADD CONSTRAINT tb_project_photo_media_format
    CHECK (format IN ('jpeg', 'png', 'heic', 'mp4', 'mov'));
ALTER TABLE tb_project_photo ADD COLUMN duration_ms integer CHECK (duration_ms > 0);
ALTER TABLE tb_project_photo ADD COLUMN audio boolean NOT NULL DEFAULT false;
ALTER TABLE tb_project_photo ADD CONSTRAINT tb_project_photo_media_metadata
    CHECK ((format IN ('mp4', 'mov')) = (duration_ms IS NOT NULL) AND (NOT audio OR duration_ms IS NOT NULL));
