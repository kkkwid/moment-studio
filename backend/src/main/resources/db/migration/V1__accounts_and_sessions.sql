CREATE TABLE tb_user (
    user_id uuid PRIMARY KEY,
    login_id varchar(32) NOT NULL UNIQUE CHECK (login_id = lower(login_id)),
    password_hash varchar(100) NOT NULL,
    user_nm varchar(80) NOT NULL,
    email varchar(254) NOT NULL UNIQUE CHECK (email = lower(email)),
    user_status varchar(16) NOT NULL CHECK (user_status IN ('PENDING', 'APPROVED', 'REJECTED', 'SUSPENDED', 'WITHDRAWN')),
    password_change_required boolean NOT NULL DEFAULT false,
    approved_by uuid REFERENCES tb_user(user_id),
    approved_at timestamptz,
    last_login_at timestamptz,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    withdrawn_at timestamptz
);
CREATE INDEX ix_user_status_created ON tb_user(user_status, created_at DESC);

CREATE TABLE tb_role (role_code varchar(20) PRIMARY KEY);
INSERT INTO tb_role VALUES ('ROLE_USER'), ('ROLE_ADMIN');
CREATE TABLE tb_user_role (
    user_id uuid NOT NULL REFERENCES tb_user(user_id),
    role_code varchar(20) NOT NULL REFERENCES tb_role(role_code),
    PRIMARY KEY (user_id, role_code)
);
CREATE INDEX ix_user_role_code ON tb_user_role(role_code);

CREATE TABLE tb_auth_session (
    session_id uuid PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES tb_user(user_id),
    created_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL,
    revoked_at timestamptz
);
CREATE INDEX ix_auth_session_user ON tb_auth_session(user_id) WHERE revoked_at IS NULL;
CREATE TABLE tb_refresh_token (
    token_hash char(64) PRIMARY KEY,
    session_id uuid NOT NULL REFERENCES tb_auth_session(session_id) ON DELETE CASCADE,
    created_at timestamptz NOT NULL,
    used_at timestamptz
);
CREATE UNIQUE INDEX ix_refresh_token_active ON tb_refresh_token(session_id) WHERE used_at IS NULL;

CREATE TABLE tb_terms_agreement (
    user_id uuid NOT NULL REFERENCES tb_user(user_id),
    agreement_type varchar(16) NOT NULL CHECK (agreement_type IN ('TERMS', 'PRIVACY')),
    version varchar(32) NOT NULL,
    agreed_at timestamptz NOT NULL,
    PRIMARY KEY (user_id, agreement_type, version)
);
CREATE TABLE tb_user_approval_log (
    log_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES tb_user(user_id),
    admin_id uuid NOT NULL REFERENCES tb_user(user_id),
    previous_status varchar(16) NOT NULL,
    new_status varchar(16) NOT NULL,
    reason varchar(500),
    created_at timestamptz NOT NULL
);
CREATE INDEX ix_user_approval_log_user ON tb_user_approval_log(user_id, log_id DESC);

CREATE TABLE tb_login_log (
    log_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id uuid REFERENCES tb_user(user_id),
    outcome varchar(32) NOT NULL,
    created_at timestamptz NOT NULL
);
CREATE TABLE tb_audit_log (
    log_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_id uuid NOT NULL REFERENCES tb_user(user_id),
    user_id uuid NOT NULL REFERENCES tb_user(user_id),
    action varchar(32) NOT NULL,
    details varchar(500) NOT NULL,
    created_at timestamptz NOT NULL
);
