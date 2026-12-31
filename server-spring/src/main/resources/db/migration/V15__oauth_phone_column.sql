-- Allow OAuth user identifiers (oauth:google:email, oauth:facebook:email) which can exceed 20 chars
ALTER TABLE users ALTER COLUMN phone TYPE VARCHAR(255);
ALTER TABLE refresh_tokens ALTER COLUMN phone TYPE VARCHAR(255);
ALTER TABLE app_events ALTER COLUMN phone TYPE VARCHAR(255);
ALTER TABLE listening_history ALTER COLUMN phone TYPE VARCHAR(255);
ALTER TABLE playlists ALTER COLUMN phone TYPE VARCHAR(255);
ALTER TABLE downloads ALTER COLUMN phone TYPE VARCHAR(255);
ALTER TABLE user_profiles ALTER COLUMN phone TYPE VARCHAR(255);
ALTER TABLE user_preferences ALTER COLUMN phone TYPE VARCHAR(255);
ALTER TABLE support_messages ALTER COLUMN phone TYPE VARCHAR(255);
ALTER TABLE catalog_plays ALTER COLUMN phone TYPE VARCHAR(255);
ALTER TABLE ai_conversations ALTER COLUMN phone TYPE VARCHAR(255);
ALTER TABLE otp_requests ALTER COLUMN phone TYPE VARCHAR(255);
ALTER TABLE sessions ALTER COLUMN phone TYPE VARCHAR(255);
