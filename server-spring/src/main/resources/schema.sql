CREATE TABLE IF NOT EXISTS otp_requests (
    id BIGSERIAL PRIMARY KEY,
    phone VARCHAR(20) NOT NULL,
    otp_hash VARCHAR(128) NOT NULL,
    salt VARCHAR(64) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    expires_at TIMESTAMP NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    verified BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX IF NOT EXISTS idx_otp_phone ON otp_requests(phone);

CREATE TABLE IF NOT EXISTS users (
    id BIGSERIAL PRIMARY KEY,
    phone VARCHAR(20) UNIQUE NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS sessions (
    id BIGSERIAL PRIMARY KEY,
    token VARCHAR(128) UNIQUE NOT NULL,
    phone VARCHAR(20) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    expires_at TIMESTAMP NOT NULL
);

CREATE TABLE IF NOT EXISTS tracks (
    id BIGSERIAL PRIMARY KEY,
    title VARCHAR(200) NOT NULL,
    artist VARCHAR(200) NOT NULL,
    album VARCHAR(200),
    duration_seconds INT NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

INSERT INTO tracks (id, title, artist, album, duration_seconds, file_name) VALUES
    (1, 'Morning Raag', 'Saavan', 'Demo Sessions', 2, 'sample-1.wav'),
    (2, 'Evening Wave', 'Saavan', 'Demo Sessions', 2, 'sample-2.wav'),
    (3, 'Night Drone', 'Saavan', 'Demo Sessions', 2, 'sample-3.wav')
ON CONFLICT (id) DO NOTHING;
SELECT setval('tracks_id_seq', GREATEST((SELECT COALESCE(MAX(id), 1) FROM tracks), 1));

CREATE TABLE IF NOT EXISTS listening_history (
    id BIGSERIAL PRIMARY KEY,
    phone VARCHAR(20) NOT NULL,
    track_id BIGINT NOT NULL REFERENCES tracks(id),
    played_at TIMESTAMP NOT NULL DEFAULT NOW(),
    seconds_played INT NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_listening_history_track ON listening_history(track_id);
CREATE INDEX IF NOT EXISTS idx_listening_history_played_at ON listening_history(played_at);
