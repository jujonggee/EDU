CREATE TABLE edu_lesson (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    author_id BIGINT NULL,
    concept VARCHAR(20) NOT NULL,
    title VARCHAR(120) NOT NULL,
    body VARCHAR(8000) NOT NULL,
    source_reference VARCHAR(250) NOT NULL,
    status VARCHAR(12) NOT NULL DEFAULT 'DRAFT',
    CONSTRAINT fk_lesson_author FOREIGN KEY (author_id) REFERENCES tb_account(id) ON DELETE SET NULL
);
CREATE TABLE edu_completion (
    learner_id BIGINT NOT NULL,
    lesson_id BIGINT NOT NULL,
    completed_at DATETIME NOT NULL,
    PRIMARY KEY (learner_id, lesson_id),
    FOREIGN KEY (learner_id) REFERENCES tb_account(id) ON DELETE CASCADE,
    FOREIGN KEY (lesson_id) REFERENCES edu_lesson(id) ON DELETE CASCADE
);
CREATE TABLE edu_attempt (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    learner_id BIGINT NOT NULL,
    concept VARCHAR(20) NOT NULL,
    left_value INT NOT NULL,
    right_value INT NOT NULL,
    issued_at DATETIME NOT NULL,
    submitted_at DATETIME NULL,
    correct BOOLEAN NULL,
    elapsed_seconds INT NULL,
    FOREIGN KEY (learner_id) REFERENCES tb_account(id) ON DELETE CASCADE,
    INDEX ix_edu_attempt_learner (learner_id, submitted_at, concept)
);
CREATE TABLE edu_guardian (
    guardian_id BIGINT NOT NULL,
    student_id BIGINT NOT NULL,
    PRIMARY KEY (guardian_id, student_id),
    FOREIGN KEY (guardian_id) REFERENCES tb_account(id) ON DELETE CASCADE,
    FOREIGN KEY (student_id) REFERENCES tb_account(id) ON DELETE CASCADE
);
INSERT INTO edu_lesson (concept,title,body,source_reference,status) VALUES
('FRACTIONS','분수의 나눗셈','분수로 나눌 때는 나누는 분수의 역수를 곱합니다. 2 ÷ (1/3)은 2 안에 1/3이 몇 개 들어가는지를 묻습니다. 1 안에 3개가 들어가므로 2 안에는 6개가 들어갑니다.','edu 자체 제작','PUBLISHED'),
('EQUATIONS','일차방정식','등식의 양변에 같은 수를 더하거나 빼면 등식이 유지됩니다. x + 7 = 12에서 양변에 7을 빼면 x = 5입니다. 구한 수를 처음 식에 넣어 등식이 성립하는지 확인하세요.','edu 자체 제작','PUBLISHED'),
('PERCENT','백분율','백분율은 전체를 100으로 보았을 때의 비율입니다. 60의 25%는 60 × 25 ÷ 100으로 구합니다. 따라서 정답은 15입니다.','edu 자체 제작','PUBLISHED');