-- Catalog (YouTube / Spotify / JioSaavn), podcasts, and app user data.

CREATE TABLE IF NOT EXISTS podcasts (
    id BIGSERIAL PRIMARY KEY,
    title VARCHAR(240) NOT NULL,
    publisher VARCHAR(240),
    description TEXT,
    image_url VARCHAR(600),
    feed_url VARCHAR(600),
    category VARCHAR(120),
    source VARCHAR(32) NOT NULL DEFAULT 'saavan',
    source_id VARCHAR(200),
    language VARCHAR(40),
    featured BOOLEAN NOT NULL DEFAULT FALSE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_podcasts_featured ON podcasts(featured) WHERE active;

CREATE TABLE IF NOT EXISTS podcast_episodes (
    id BIGSERIAL PRIMARY KEY,
    podcast_id BIGINT NOT NULL REFERENCES podcasts(id) ON DELETE CASCADE,
    title VARCHAR(400) NOT NULL,
    description TEXT,
    audio_url VARCHAR(800),
    duration_seconds INT NOT NULL DEFAULT 0,
    published_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_podcast_episodes_podcast ON podcast_episodes(podcast_id);

CREATE TABLE IF NOT EXISTS featured_songs (
    id BIGSERIAL PRIMARY KEY,
    provider VARCHAR(24) NOT NULL,
    source_id VARCHAR(200) NOT NULL,
    title VARCHAR(300) NOT NULL,
    artist VARCHAR(300),
    artwork_url VARCHAR(600),
    stream_url VARCHAR(800),
    section VARCHAR(60) NOT NULL DEFAULT 'new_releases',
    sort_order INT NOT NULL DEFAULT 0,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    UNIQUE (provider, source_id, section)
);

CREATE TABLE IF NOT EXISTS catalog_plays (
    id BIGSERIAL PRIMARY KEY,
    phone VARCHAR(20),
    provider VARCHAR(24) NOT NULL,
    source_id VARCHAR(200) NOT NULL,
    title VARCHAR(300),
    artist VARCHAR(300),
    seconds_played INT NOT NULL DEFAULT 0,
    played_at TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_catalog_plays_phone ON catalog_plays(phone);
CREATE INDEX IF NOT EXISTS idx_catalog_plays_played_at ON catalog_plays(played_at);

CREATE TABLE IF NOT EXISTS user_profiles (
    phone VARCHAR(20) PRIMARY KEY,
    name VARCHAR(120),
    email VARCHAR(200),
    avatar_url VARCHAR(600),
    country VARCHAR(80),
    gender VARCHAR(20),
    updated_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS user_preferences (
    phone VARCHAR(20) PRIMARY KEY,
    prefs TEXT NOT NULL DEFAULT '{}',
    updated_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS support_messages (
    id BIGSERIAL PRIMARY KEY,
    phone VARCHAR(20) NOT NULL,
    topic VARCHAR(60),
    message TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'open',
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_support_messages_phone ON support_messages(phone);
