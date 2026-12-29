-- Add verified Saavan playlist and identity facts for strict AI replies.

INSERT INTO ai_knowledge (category, title, content) VALUES
('about', 'Brand identity', 'Saavan is a self-hosted music platform built by Rahul Singh. It is not JioSaavan, Spotify, YouTube Music or any other music app. Saavan does not have JioSaavan features or branding.'),
('library', 'Create a playlist', 'To create a playlist in Saavan: open Library, tap Create Playlist, enter a playlist name, and save it. To add a track, tap the + button on the track and choose the playlist.'),
('library', 'Manage playlists', 'Playlists appear in Library. From Library you can rename or delete a playlist. Deleting a playlist does not delete the tracks.'),
('library', 'Favorites and Library', 'The Library screen shows playlists, liked songs and recently played tracks. Tap the heart icon on a track to like it. Liked songs are saved under Favorites.'),
('playback', 'Player controls', 'The player bar shows the current track. Use play, pause, next and previous buttons. Repeat and shuffle controls are in the player bar.'),
('settings', 'Settings on Saavan', 'Open Settings to change streaming quality, language, theme and notification preferences. Streaming quality options are Lossless, High and Normal.');
