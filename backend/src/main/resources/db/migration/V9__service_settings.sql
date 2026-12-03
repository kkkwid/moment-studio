CREATE TABLE tb_service_settings (
    id boolean PRIMARY KEY CHECK (id),
    registration_open boolean NOT NULL DEFAULT true,
    video_paused boolean NOT NULL DEFAULT false,
    retention_hours integer CHECK (retention_hours BETWEEN 1 AND 168),
    monthly_ai_budget_krw bigint NOT NULL DEFAULT 0 CHECK (monthly_ai_budget_krw BETWEEN 0 AND 10000000),
    notice varchar(500) NOT NULL DEFAULT ''
);
INSERT INTO tb_service_settings(id) VALUES (true);
