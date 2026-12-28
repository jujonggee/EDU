CREATE TABLE tb_menu_setting (
    menu VARCHAR(24) PRIMARY KEY,
    enabled BOOLEAN NOT NULL
);

CREATE TABLE tb_account_menu (
    account_id BIGINT NOT NULL,
    menu VARCHAR(24) NOT NULL,
    allowed BOOLEAN NOT NULL,
    PRIMARY KEY (account_id, menu),
    CONSTRAINT fk_account_menu_account FOREIGN KEY (account_id) REFERENCES tb_account(id) ON DELETE CASCADE
);
