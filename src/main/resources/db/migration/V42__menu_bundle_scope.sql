CREATE TABLE tb_account_bundle_scope (
    account_id BIGINT PRIMARY KEY,
    FOREIGN KEY (account_id) REFERENCES tb_account(id) ON DELETE CASCADE
);

CREATE TABLE tb_role_bundle_scope (
    role VARCHAR(20) PRIMARY KEY,
    restricted BOOLEAN NOT NULL
);

INSERT INTO tb_account_bundle_scope(account_id)
SELECT DISTINCT assignment.account_id
FROM tb_account_permission_bundle assignment
JOIN tb_account account ON account.id=assignment.account_id
JOIN tb_permission_bundle bundle ON bundle.id=assignment.bundle_id AND bundle.role=account.role;

INSERT INTO tb_role_bundle_scope(role, restricted)
VALUES ('TENANT', FALSE), ('VENDOR', FALSE), ('OWNER', FALSE), ('ADMIN', FALSE);

UPDATE tb_role_bundle_scope SET restricted=TRUE
WHERE role IN (SELECT role FROM tb_permission_bundle WHERE default_for_role=TRUE);
