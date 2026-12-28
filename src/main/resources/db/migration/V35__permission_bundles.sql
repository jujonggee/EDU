CREATE TABLE tb_permission_bundle (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    name VARCHAR(80) NOT NULL UNIQUE
);

CREATE TABLE tb_permission_bundle_menu (
    bundle_id BIGINT NOT NULL,
    menu VARCHAR(24) NOT NULL,
    PRIMARY KEY (bundle_id, menu),
    FOREIGN KEY (bundle_id) REFERENCES tb_permission_bundle(id) ON DELETE CASCADE
);


CREATE TABLE tb_account_permission_bundle (
    account_id BIGINT NOT NULL,
    bundle_id BIGINT NOT NULL,
    PRIMARY KEY (account_id, bundle_id),
    FOREIGN KEY (account_id) REFERENCES tb_account(id) ON DELETE CASCADE,
    FOREIGN KEY (bundle_id) REFERENCES tb_permission_bundle(id) ON DELETE CASCADE
);

