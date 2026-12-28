CREATE TABLE tb_admin_invitation (
    secret_key CHAR(64) PRIMARY KEY,
    issued_by BIGINT NOT NULL REFERENCES tb_account(id),
    expires_at DATETIME NOT NULL,
    index ix_admin_invite_expiry (expires_at)
);
