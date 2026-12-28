CREATE TABLE edu_textbook_import_lock (
    id INT PRIMARY KEY
);
INSERT INTO edu_textbook_import_lock(id) VALUES(1);

CREATE TABLE edu_textbook_edition (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    series_key VARCHAR(96) NOT NULL,
    revision INT NOT NULL,
    grade INT NOT NULL,
    semester INT NOT NULL,
    subject VARCHAR(24) NOT NULL,
    course VARCHAR(100) NOT NULL,
    publisher VARCHAR(100) NOT NULL,
    book_title VARCHAR(160) NOT NULL,
    edition_label VARCHAR(100) NOT NULL,
    source_url VARCHAR(500) NOT NULL,
    released_on DATE NOT NULL,
    published_at DATETIME NULL,
    UNIQUE (series_key, revision),
    INDEX ix_textbook_catalog (grade, semester, subject, publisher)
);

CREATE TABLE edu_textbook_unit (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    edition_id BIGINT NOT NULL,
    position_no INT NOT NULL,
    topic VARCHAR(200) NOT NULL,
    scope_text VARCHAR(1000) NOT NULL,
    state VARCHAR(12) NOT NULL DEFAULT 'QUEUED',
    attempts INT NOT NULL DEFAULT 0,
    next_attempt DATETIME NOT NULL,
    claim_token VARCHAR(36) NULL,
    lease_until DATETIME NULL,
    content_json TEXT NULL,
    FOREIGN KEY (edition_id) REFERENCES edu_textbook_edition(id),
    UNIQUE (edition_id, position_no),
    INDEX ix_textbook_queue (state, next_attempt, id)
);
