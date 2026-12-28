-- Admin operations tables for the Saavan Pulse admin console.

CREATE TABLE IF NOT EXISTS admin_settings (
    key VARCHAR(120) PRIMARY KEY,
    value TEXT,
    updated_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS admin_broadcasts (
    id BIGSERIAL PRIMARY KEY,
    title VARCHAR(200) NOT NULL,
    audience VARCHAR(120),
    body TEXT,
    created_by VARCHAR(120),
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS moderation_tickets (
    id BIGSERIAL PRIMARY KEY,
    target VARCHAR(200) NOT NULL,
    category VARCHAR(60),
    summary TEXT,
    status VARCHAR(30) NOT NULL DEFAULT 'Open',
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS ad_campaigns (
    id BIGSERIAL PRIMARY KEY,
    brand VARCHAR(200) NOT NULL,
    format VARCHAR(200),
    targeting VARCHAR(200),
    impressions BIGINT NOT NULL DEFAULT 0,
    ctr_ltr NUMERIC(6,1) DEFAULT 0,
    spend NUMERIC(14,2) DEFAULT 0,
    status VARCHAR(30) NOT NULL DEFAULT 'Live',
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS royalty_agreements (
    id BIGSERIAL PRIMARY KEY,
    label VARCHAR(200) NOT NULL,
    streams BIGINT NOT NULL DEFAULT 0,
    payout NUMERIC(14,2) DEFAULT 0,
    tax_status VARCHAR(80),
    status VARCHAR(30) NOT NULL DEFAULT 'Pending',
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS regional_circles (
    id BIGSERIAL PRIMARY KEY,
    region VARCHAR(120) NOT NULL,
    languages VARCHAR(200),
    listeners BIGINT NOT NULL DEFAULT 0,
    avg_hours NUMERIC(5,2) DEFAULT 0,
    latency_ms INT DEFAULT 0,
    status VARCHAR(30) NOT NULL DEFAULT 'Healthy',
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS artists (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(200) UNIQUE NOT NULL,
    label VARCHAR(200),
    primary_genre VARCHAR(200),
    monthly_listeners BIGINT NOT NULL DEFAULT 0,
    followers BIGINT NOT NULL DEFAULT 0,
    verified BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);
