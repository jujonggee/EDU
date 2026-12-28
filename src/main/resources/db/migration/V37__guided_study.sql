CREATE TABLE edu_study_attempt (
    learner_id BIGINT NOT NULL,
    submission_id VARCHAR(36) NOT NULL,
    unit_id VARCHAR(48) NOT NULL,
    subject VARCHAR(12) NOT NULL,
    answers VARCHAR(40) NOT NULL,
    correct_count INT NOT NULL,
    question_count INT NOT NULL,
    submitted_at DATETIME NOT NULL,
    PRIMARY KEY (learner_id, submission_id),
    FOREIGN KEY (learner_id) REFERENCES tb_account(id) ON DELETE CASCADE,
    INDEX ix_study_unit (learner_id, unit_id, submitted_at),
    INDEX ix_study_report (learner_id, submitted_at)
);
