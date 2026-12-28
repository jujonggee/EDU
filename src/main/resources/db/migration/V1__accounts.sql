CREATE TABLE tb_account (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    login_key CHAR(64) NOT NULL UNIQUE,
    login_cipher VARCHAR(512) NOT NULL,
    name_cipher VARCHAR(1024) NOT NULL,
    phone_cipher VARCHAR(512) NOT NULL,
    phone_key CHAR(64) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(20) NOT NULL,
    enabled BOOLEAN NOT NULL,
    INDEX ix_account_phone (phone_key, role, enabled)
);
CREATE TABLE tb_recovery (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    account_id BIGINT NOT NULL REFERENCES tb_account(id) ON DELETE CASCADE,
    purpose VARCHAR(12) NOT NULL,
    secret_key CHAR(64) NOT NULL,
    session_key CHAR(64) NOT NULL,
    expires_at DATETIME NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    used BOOLEAN NOT NULL DEFAULT FALSE,
    INDEX ix_recovery_session (session_key, purpose, id)
);
