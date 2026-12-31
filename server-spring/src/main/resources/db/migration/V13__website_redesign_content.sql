-- Website redesign content: match the new Saavan website copy.

INSERT INTO site_content (key, value) VALUES
('hero', $json$
{
  "badge": "Open source · Self-hosted",
  "titleHtml": "Your music. Your<br>server. <span class=\"green\">Your Saavan.</span>",
  "lead": "A free, self-hosted music server and Android app. Stream your own collection without ads, tracking, or third-party accounts.",
  "note": "Free forever · MIT licensed"
}
$json$),
('callouts', $json$[
  {"title": "Zero ads", "text": "No third-party tracking"},
  {"title": "Your data", "text": "Stored on your server"},
  {"title": "Open source", "text": "MIT licensed"}
]$json$),
('features', $json$[
  {"title": "Run it on your server", "text": "Host Saavan on your own computer or server. Your audio files stay where you put them."},
  {"title": "Private by design", "text": "No ads, no tracking, and no third-party accounts. Sign in with a one-time code sent to your phone."},
  {"title": "Listen on Android", "text": "Stream your own library to your phone with Saavan's native Kotlin app."}
]$json$),
('roadmap', $json$
{
  "server": [
    "Phone OTP login with expiry, attempt limit and rate limiting",
    "Signed JWT sessions with refresh token rotation",
    "Music streaming API with signed links and range requests",
    "PostgreSQL database with versioned Flyway migrations",
    "Listening history saved on your server",
    "Free public HTTPS link, no domain needed"
  ],
  "planned": [
    "Web player with play, pause, next, seek and queue",
    "Library, search and playlists in the web UI",
    "Lyrics and album art",
    "Smart recommendations from your listening stats"
  ]
}
$json$),
('setup', $json$[
  {"title": "Run your server", "text": "Start the Saavan Spring Boot server on your computer or a host you control."},
  {"title": "Add your music", "text": "Put your audio files in the media folder and add the track details."},
  {"title": "Open the app", "text": "Sign in with your phone number and a one-time code, then start listening."}
]$json$),
('devinfo', $json$
{
  "title": "Built by Rahul Singh.",
  "bio": "Rahul designs and maintains the Saavan server and Android app. The project uses Java, Spring Boot, PostgreSQL, Flyway, Scala, and Kotlin."
}
$json$),
('faq', $json$[
  {"q": "Is Saavan Music free?", "a": "Yes. Saavan Music is free forever and open source under the MIT License—with no subscriptions, paywalls, or user limits."},
  {"q": "Does Saavan show ads or track me?", "a": "No. There are no ads, no analytics, and no third-party accounts. Saavan talks only to your own server."},
  {"q": "How do I install Saavan on Android?", "a": "Open the official Saavan website on your Android phone, tap Download APK, open the downloaded file, allow installation from your browser if asked, then sign in with your phone number."}
]$json$)
ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_at = NOW();

UPDATE ai_knowledge SET content = 'Saavan Music is a free, open-source, self-hosted music server and Android app. It streams the user''s own music collection without ads, tracking, or third-party accounts.'
WHERE title = 'What is Saavan';
