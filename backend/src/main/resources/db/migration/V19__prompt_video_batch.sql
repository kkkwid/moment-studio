DROP INDEX ix_prompt_video_active_owner;
CREATE INDEX ix_prompt_video_active_owner ON tb_prompt_video(owner_id)
    WHERE status IN ('QUEUED','SUBMITTING','GENERATING','ASSEMBLING');
