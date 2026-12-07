CREATE TABLE site_sessions (
    token_hash CHAR(64) NOT NULL,
    user_id BIGINT NOT NULL,
    csrf VARCHAR(43) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMP NOT NULL,
    PRIMARY KEY (token_hash),
    KEY idx_site_sessions_expires (expires_at),
    CONSTRAINT fk_site_sessions_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE site_limits (
    name VARCHAR(255) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    uses INT NOT NULL,
    PRIMARY KEY (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
