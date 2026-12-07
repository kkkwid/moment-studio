CREATE EXTENSION IF NOT EXISTS pgcrypto WITH SCHEMA public;

CREATE FUNCTION public.moment_encrypt_text(value text, secret text) RETURNS bytea
LANGUAGE plpgsql STRICT SECURITY INVOKER SET search_path = pg_catalog, public
AS $$
BEGIN
    IF octet_length(secret) < 32 THEN
        RAISE EXCEPTION 'Encryption key must contain at least 32 bytes';
    END IF;
    RETURN public.pgp_sym_encrypt(value, secret, 'cipher-algo=aes256,compress-algo=0,s2k-mode=3');
END;
$$;

CREATE FUNCTION public.moment_decrypt_text(value bytea, secret text) RETURNS text
LANGUAGE plpgsql STRICT SECURITY INVOKER SET search_path = pg_catalog, public
AS $$
BEGIN
    IF octet_length(secret) < 32 THEN
        RAISE EXCEPTION 'Encryption key must contain at least 32 bytes';
    END IF;
    RETURN public.pgp_sym_decrypt(value, secret);
END;
$$;

REVOKE EXECUTE ON FUNCTION public.moment_encrypt_text(text, text) FROM PUBLIC;
REVOKE EXECUTE ON FUNCTION public.moment_decrypt_text(bytea, text) FROM PUBLIC;
CREATE TABLE tb_prompt_video (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES tb_user(user_id),
    prompt_ciphertext bytea,
    aspect varchar(4) NOT NULL CHECK (aspect IN ('9:16','16:9')),
    status text NOT NULL CHECK (status IN ('QUEUED','SUBMITTING','GENERATING','COMPLETED','FAILED','EXPIRED')),
    operation text,
    error_code varchar(40),
    created_at timestamptz NOT NULL DEFAULT now(),
    next_at timestamptz NOT NULL DEFAULT now(),
    expires_at timestamptz
);
CREATE UNIQUE INDEX ix_prompt_video_active_owner ON tb_prompt_video(owner_id)
    WHERE status IN ('QUEUED','SUBMITTING','GENERATING');
CREATE INDEX ix_prompt_video_queue ON tb_prompt_video(next_at) WHERE status IN ('QUEUED','SUBMITTING','GENERATING');
CREATE INDEX ix_prompt_video_owner ON tb_prompt_video(owner_id,created_at DESC);
