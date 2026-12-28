CREATE TABLE tb_management_group (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(80) NOT NULL UNIQUE
);

ALTER TABLE tb_account ADD COLUMN management_group_id BIGINT NULL;
ALTER TABLE tb_account
    ADD CONSTRAINT fk_account_management_group FOREIGN KEY (management_group_id)
        REFERENCES tb_management_group(id) ON DELETE SET NULL;

CREATE VIEW v_management_access AS
    SELECT id AS account_id, id AS owner_id FROM tb_account
    UNION ALL
    SELECT viewer.id, peer.id
    FROM tb_account viewer JOIN tb_account peer
        ON peer.management_group_id=viewer.management_group_id AND peer.id<>viewer.id
    WHERE viewer.enabled=true AND viewer.role IN ('OWNER','ADMIN') AND peer.role IN ('OWNER','ADMIN');

