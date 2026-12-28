-- AI conversation memory and knowledge base for Saavan AI.

CREATE TABLE IF NOT EXISTS ai_conversations (
    id BIGSERIAL PRIMARY KEY,
    phone VARCHAR(20) NOT NULL,
    title VARCHAR(200) NOT NULL DEFAULT 'New conversation',
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_ai_conversations_phone ON ai_conversations(phone);
CREATE INDEX IF NOT EXISTS idx_ai_conversations_updated ON ai_conversations(updated_at DESC);

CREATE TABLE IF NOT EXISTS ai_messages (
    id BIGSERIAL PRIMARY KEY,
    conversation_id BIGINT NOT NULL REFERENCES ai_conversations(id) ON DELETE CASCADE,
    role VARCHAR(20) NOT NULL,
    content TEXT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_ai_messages_conversation ON ai_messages(conversation_id, created_at);

CREATE TABLE IF NOT EXISTS ai_knowledge (
    id BIGSERIAL PRIMARY KEY,
    category VARCHAR(80) NOT NULL,
    title VARCHAR(200) NOT NULL,
    content TEXT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_ai_knowledge_category ON ai_knowledge(category);

CREATE TABLE IF NOT EXISTS ai_feedback (
    id BIGSERIAL PRIMARY KEY,
    phone VARCHAR(20) NOT NULL,
    conversation_id BIGINT REFERENCES ai_conversations(id) ON DELETE CASCADE,
    message_id BIGINT REFERENCES ai_messages(id) ON DELETE CASCADE,
    rating INT NOT NULL,
    feedback TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_ai_feedback_phone ON ai_feedback(phone);

INSERT INTO ai_knowledge (category, title, content) VALUES
('about', 'What is Saavan', 'Saavan Music is a free, open-source, self-hosted music server and Android app. It streams the user''s own music collection without ads, tracking, or third-party accounts.'),
('features', 'Privacy', 'Saavan does not show ads and does not track users. Music and account data stay on the user''s own server.'),
('auth', 'Login', 'Saavan uses phone number OTP login. There are no passwords and no Google or Facebook login.'),
('playback', 'Playing music', 'To play music, open the app, browse tracks, and tap a song. Use play, pause, next, and previous controls in the player bar.'),
('library', 'Playlists', 'Users can create, rename, and delete playlists from the Library screen. Tracks can be added to playlists with the plus button.'),
('library', 'Favorites', 'Tapping the heart icon next to a track likes it. Liked songs appear in the Library under Favorites.'),
('downloads', 'Offline', 'Long-press a track and choose Download to save it offline. Downloaded tracks play without internet.'),
('settings', 'Audio quality', 'Streaming quality can be changed in Settings. Options include Lossless, High, and Normal.'),
('admin', 'Admin dashboard', 'The admin dashboard is available at /admin on the Saavan server and is unlocked with SAAVAN_ADMIN_KEY.'),
('website', 'Website', 'The Saavan website and admin dashboard are served by the same Spring Boot server at https://saavan-server.onrender.com.'),
('open-source', 'License', 'Saavan is open source under the MIT license. Code repositories are github.com/irahulsingh9/saavan-server and github.com/irahulsingh9/saavan-android.')
ON CONFLICT DO NOTHING;
