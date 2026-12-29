-- Widen phone/owner columns so guest ids fit, and add more verified Saavan knowledge.

ALTER TABLE ai_conversations ALTER COLUMN phone TYPE VARCHAR(128);
ALTER TABLE ai_feedback ALTER COLUMN phone TYPE VARCHAR(128);
ALTER TABLE ai_conversations ALTER COLUMN title TYPE VARCHAR(200);

INSERT INTO ai_knowledge (category, title, content) VALUES
('downloads', 'Android APK release', 'The Android APK is not released yet. The Download buttons on the website are locked until 31 December 2026, 11:59 PM IST. After that time, use the Download button on the website, open the APK on Android, and allow install if asked.'),
('website', 'Pre-registration', 'You can pre-register on the website with the Pre-register button. Enter your name and a 10-digit mobile number. You get a pre-registration number, and Saavan will contact you when the app opens.'),
('website', 'App preview', 'The website shows an app preview video and screenshots on the home page and on /app.html. Use the App preview buttons to switch screens.'),
('troubleshooting', 'Login and OTP help', 'Saavan uses phone number OTP login. If OTP does not arrive, check the phone format (+91XXXXXXXXXX), wait 30 seconds and retry, and check the SMS spam folder. OTP expires in 5 minutes.'),
('troubleshooting', 'Playback help', 'If music does not play, check the internet connection, restart the app, clear app data, and log in again. Slow loading can be caused by the free Render server waking up after 15 minutes idle.'),
('account', 'Delete account', 'Open Profile then Delete Account. This permanently removes the account, playlists, liked songs, and all data. It cannot be undone.');
