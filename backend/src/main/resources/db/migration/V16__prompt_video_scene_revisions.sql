ALTER TABLE tb_prompt_video
    ADD COLUMN revision_of uuid REFERENCES tb_prompt_video(id),
    ADD COLUMN replacement_scene integer,
    ADD CONSTRAINT ck_prompt_video_replacement_scene CHECK (
        (revision_of IS NULL AND replacement_scene IS NULL) OR
        (revision_of IS NOT NULL AND replacement_scene IS NOT NULL AND replacement_scene BETWEEN 1 AND provider_scenes)
    );
