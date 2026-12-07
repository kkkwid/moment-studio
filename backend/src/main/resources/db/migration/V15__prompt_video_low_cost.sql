ALTER TABLE tb_prompt_video
    ADD COLUMN mode text NOT NULL DEFAULT 'FULL' CHECK (mode IN ('FULL','LOW_COST')),
    ADD COLUMN caption_ciphertext bytea,
    ADD CONSTRAINT ck_prompt_video_low_cost_length CHECK (mode <> 'LOW_COST' OR target_seconds = 30);
ALTER TABLE tb_prompt_video
    ADD COLUMN provider_scenes integer GENERATED ALWAYS AS
        (CASE WHEN mode = 'LOW_COST' THEN 1 ELSE (target_seconds + 7) / 8 END) STORED,
    ADD CONSTRAINT ck_prompt_video_provider_progress CHECK (completed_scenes <= provider_scenes);
