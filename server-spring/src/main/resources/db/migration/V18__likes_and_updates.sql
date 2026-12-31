CREATE TABLE IF NOT EXISTS user_likes (
    id BIGSERIAL PRIMARY KEY,
    phone VARCHAR(255) NOT NULL,
    provider VARCHAR(40) NOT NULL,
    source_id VARCHAR(160) NOT NULL,
    title VARCHAR(300) NOT NULL,
    artist VARCHAR(300),
    artwork_url TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (phone, provider, source_id)
);

CREATE INDEX IF NOT EXISTS idx_user_likes_created ON user_likes (created_at DESC);
