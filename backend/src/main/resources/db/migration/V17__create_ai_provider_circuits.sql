CREATE TABLE ai_provider_circuits (
    provider VARCHAR(16) NOT NULL,
    consecutive_failures INT NOT NULL DEFAULT 0,
    opened_at DATETIME(6) NULL,
    probe_failures INT NOT NULL DEFAULT 0,
    next_probe_at DATETIME(6) NULL,
    PRIMARY KEY (provider),
    CONSTRAINT ck_ai_provider_circuits_provider CHECK (provider IN ('OPENAI', 'ANTHROPIC', 'GEMINI')),
    CONSTRAINT ck_ai_provider_circuits_probe CHECK ((opened_at IS NULL) = (next_probe_at IS NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE ai_provider_circuit_openings (
    id BIGINT NOT NULL AUTO_INCREMENT,
    provider VARCHAR(16) NOT NULL,
    cause VARCHAR(32) NOT NULL,
    opened_at DATETIME(6) NOT NULL,
    closed_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    KEY ix_ai_provider_circuit_openings_opened (opened_at, id),
    KEY ix_ai_provider_circuit_openings_provider (provider, closed_at),
    CONSTRAINT fk_ai_provider_circuit_openings_provider FOREIGN KEY (provider)
        REFERENCES ai_provider_circuits (provider)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE ai_reply_jobs
    ADD COLUMN generation_source VARCHAR(16) NULL,
    ADD COLUMN generation_model VARCHAR(64) NULL;

ALTER TABLE ai_auto_comment_jobs
    ADD COLUMN generation_source VARCHAR(16) NULL,
    ADD COLUMN generation_model VARCHAR(64) NULL;
