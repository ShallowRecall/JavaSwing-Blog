-- An account made while sign-up asks for an address carries it, and the time its owner confirmed it. An
-- account without an address, made while anybody could sign up, needs no confirmation.
ALTER TABLE users
    ADD COLUMN email VARCHAR(254) NULL AFTER password_hash,
    ADD COLUMN email_verified_at TIMESTAMP NULL AFTER email,
    ADD CONSTRAINT uq_users_email UNIQUE (email);

-- The link mailed to an address. Only the hash of its token is kept, as with sessions.
CREATE TABLE email_tokens (
    token_hash CHAR(64) NOT NULL,
    user_id BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMP NOT NULL,
    PRIMARY KEY (token_hash),
    KEY idx_email_tokens_expires (expires_at),
    CONSTRAINT fk_email_tokens_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
