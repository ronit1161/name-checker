-- Requires MySQL 8.0.16 or newer so CHECK constraints are enforced.
CREATE TABLE usernames (
    id BIGINT NOT NULL AUTO_INCREMENT,
    username VARCHAR(16) CHARACTER SET ascii COLLATE ascii_general_ci NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uq_usernames_username UNIQUE (username),
    CONSTRAINT chk_usernames_length CHECK (CHAR_LENGTH(username) BETWEEN 4 AND 16),
    CONSTRAINT chk_usernames_alphanumeric CHECK (username NOT REGEXP '[^A-Za-z0-9]')
) ENGINE=InnoDB
  DEFAULT CHARACTER SET=ascii
  COLLATE=ascii_general_ci;
