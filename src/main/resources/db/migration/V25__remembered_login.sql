CREATE TABLE tb_remembered_login (
    token_key CHAR(64) PRIMARY KEY,
    account_id BIGINT NOT NULL,
    auth_version BIGINT NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_remembered_login_account FOREIGN KEY (account_id) REFERENCES tb_account(id) ON DELETE CASCADE,
    INDEX ix_remembered_login_expiry (expires_at)
);
