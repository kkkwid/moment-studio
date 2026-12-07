ALTER TABLE tb_video_project ADD COLUMN shorts_workflow text
    CHECK (shorts_workflow IS NULL OR (kind = 'SHORTS' AND shorts_workflow IN ('UPLOAD','LINK')));

UPDATE tb_video_project project
SET shorts_workflow = CASE
    WHEN EXISTS (SELECT 1 FROM tb_project_photo media WHERE media.project_id=project.id
                 AND media.removed_at IS NULL AND media.label <> '링크 원본') THEN 'UPLOAD'
    WHEN EXISTS (SELECT 1 FROM tb_shorts_reference ref WHERE ref.project_id=project.id)
      OR EXISTS (SELECT 1 FROM tb_project_photo media WHERE media.project_id=project.id
                 AND media.label = '링크 원본') THEN 'LINK'
    ELSE 'UPLOAD'
END
WHERE kind='SHORTS';
