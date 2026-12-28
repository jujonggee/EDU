CREATE TABLE tb_user_activity (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    occurred_at DATETIME(6) NOT NULL,
    actor_id BIGINT NOT NULL,
    actor_name_cipher VARCHAR(1024),
    actor_role VARCHAR(20),
    menu VARCHAR(32) NOT NULL,
    activity_type VARCHAR(12) NOT NULL,
    action_label VARCHAR(100) NOT NULL,
    target_label VARCHAR(180),
    INDEX ix_user_activity_period (occurred_at, id),
    INDEX ix_user_activity_history (activity_type, occurred_at, id),
    INDEX ix_user_activity_actor (activity_type, actor_id, occurred_at, id)
);
