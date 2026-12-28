CREATE TABLE user_entities (
    id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    name VARCHAR(120) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    display_name VARCHAR(120) NOT NULL
);

CREATE TABLE user_credentials (
    credential_id VARCHAR(1400) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    user_entity_user_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    public_key BLOB NOT NULL,
    signature_count BIGINT NOT NULL,
    uv_initialized BOOLEAN NOT NULL,
    backup_eligible BOOLEAN NOT NULL,
    authenticator_transports VARCHAR(255) NOT NULL,
    public_key_credential_type VARCHAR(100) NOT NULL,
    backup_state BOOLEAN NOT NULL,
    attestation_object MEDIUMBLOB NOT NULL,
    attestation_client_data_json MEDIUMBLOB NOT NULL,
    created DATETIME(6) NOT NULL,
    last_used DATETIME(6) NULL,
    label VARCHAR(255) NOT NULL,
    FOREIGN KEY (user_entity_user_id) REFERENCES user_entities(id) ON DELETE CASCADE
);
