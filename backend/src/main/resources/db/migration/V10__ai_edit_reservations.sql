CREATE TABLE tb_ai_edit_reservation (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES tb_user(user_id),
    period date NOT NULL,
    reserved_krw bigint NOT NULL CHECK (reserved_krw > 0),
    input_tokens integer CHECK (input_tokens >= 0),
    output_tokens integer CHECK (output_tokens >= 0),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX ix_ai_edit_reservation_period ON tb_ai_edit_reservation(period);
