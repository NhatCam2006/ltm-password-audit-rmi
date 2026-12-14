CREATE TABLE IF NOT EXISTS users (
    id SERIAL PRIMARY KEY,
    username VARCHAR(50) UNIQUE NOT NULL,
    password_hash VARCHAR(64) NOT NULL,
    salt VARCHAR(32) NOT NULL,
    display_name VARCHAR(100),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS audit_jobs (
    job_id VARCHAR(64) PRIMARY KEY,
    target_hash VARCHAR(64) NOT NULL,
    hash_iterations INT NOT NULL,
    run_all_mode BOOLEAN DEFAULT FALSE,
    status VARCHAR(32) NOT NULL,
    found_password VARCHAR(255),
    winning_strategy VARCHAR(64),
    winning_worker_id VARCHAR(64),
    total_duration_ms BIGINT DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS strategy_runs (
    id SERIAL PRIMARY KEY,
    job_id VARCHAR(64) REFERENCES audit_jobs(job_id) ON DELETE CASCADE,
    strategy_name VARCHAR(64) NOT NULL,
    worker_id VARCHAR(64),
    attempt_no INT NOT NULL DEFAULT 1,
    status VARCHAR(32) NOT NULL,
    attempts_count BIGINT DEFAULT 0,
    duration_ms BIGINT DEFAULT 0,
    speed_hps DOUBLE PRECISION DEFAULT 0,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
