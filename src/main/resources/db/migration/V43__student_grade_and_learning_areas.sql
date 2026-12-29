ALTER TABLE tb_account ADD COLUMN default_grade INTEGER NULL
    CHECK (default_grade BETWEEN 1 AND 12);

CREATE TABLE tb_grade_learning_area (
    grade INTEGER PRIMARY KEY CHECK (grade BETWEEN 1 AND 12)
);

CREATE TABLE tb_grade_learning_area_subject (
    grade INTEGER NOT NULL,
    subject VARCHAR(24) NOT NULL,
    PRIMARY KEY (grade, subject),
    FOREIGN KEY (grade) REFERENCES tb_grade_learning_area(grade) ON DELETE CASCADE
);
