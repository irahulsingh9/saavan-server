-- Remove Android app content from the live website and AI knowledge.

DELETE FROM site_content WHERE key IN ('preview', 'download');

UPDATE site_content SET value = $json$
{
  "badge": "Open source · Self-hosted",
  "titleHtml": "Your music.<br>Your server.<br><span class=\"green\">Your Saavan.</span>",
  "lead": "A free, self-hosted music server. Stream your own collection without ads, tracking, or third-party accounts.",
  "note": "Free forever · MIT licensed"
}
$json$, updated_at = NOW() WHERE key = 'hero';

UPDATE site_content SET value = $json$
[
  {"title": "Run it on your server", "text": "Host Saavan on your own computer or server. Your audio files stay where you put them."},
  {"title": "Private by design", "text": "No ads, no tracking, and no third-party accounts. Sign in with a one-time code sent to your phone."},
  {"title": "Open source on GitHub", "text": "The full server code is on GitHub under the MIT license. Free forever."}
]
$json$, updated_at = NOW() WHERE key = 'features';

UPDATE site_content SET value = $json$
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
$json$, updated_at = NOW() WHERE key = 'roadmap';

UPDATE site_content SET value = $json$
[
  {"title": "Run your server", "text": "Start the Saavan Spring Boot server on your computer or a host you control."},
  {"title": "Add your music", "text": "Put your audio files in the media folder and add the track details."},
  {"title": "Sign in and listen", "text": "Sign in with your phone number and a one-time code, then start listening."}
]
$json$, updated_at = NOW() WHERE key = 'setup';

UPDATE site_content SET value = $json$
{
  "title": "Built by Rahul Singh.",
  "bio": "Rahul designs and maintains Saavan. The project uses Java, Spring Boot, PostgreSQL, Flyway, and Scala."
}
$json$, updated_at = NOW() WHERE key = 'devinfo';

UPDATE site_content SET value = $json$
[
  {"q": "Is Saavan Music free?", "a": "Yes. Saavan Music is free and open source under the MIT license. You only pay for your own server if you choose to host it online."},
  {"q": "Does Saavan show ads or track me?", "a": "No. There are no ads, no analytics, and no third-party accounts. Saavan talks only to your own server."},
  {"q": "How do I run Saavan?", "a": "Clone the saavan-server repository from GitHub, set the required environment variables, and run the Spring Boot server. The README has the full steps."}
]
$json$, updated_at = NOW() WHERE key = 'faq';

UPDATE ai_knowledge SET content = 'Saavan Music is a free, open-source, self-hosted music server. It streams the user''s own music collection without ads, tracking, or third-party accounts.'
WHERE title = 'What is Saavan';

UPDATE ai_knowledge SET content = 'To play music, open Saavan, browse tracks, and tap a song. Use play, pause, next, and previous controls in the player bar.'
WHERE title = 'Playing music';

UPDATE ai_knowledge SET content = 'Saavan is open source under the MIT license. The server code is at github.com/irahulsingh9/saavan-server.'
WHERE title = 'License';

DELETE FROM ai_knowledge WHERE title IN ('Android APK release', 'Pre-registration', 'App preview');
