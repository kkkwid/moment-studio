ALTER TABLE tb_project_edit_plan ADD COLUMN template text NOT NULL DEFAULT 'DIRECT'
    CHECK (template IN ('DIRECT','TRAVEL','HIGHLIGHTS','MONO'));
