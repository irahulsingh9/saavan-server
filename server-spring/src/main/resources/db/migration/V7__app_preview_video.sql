-- Point the website app preview at the recorded app tour video.

UPDATE site_content
SET value = $json$
[
  {"label": "App tour", "screen": "assets/app-preview.mp4", "desc": "Watch the Saavan Android app in action across login, onboarding, home, profile and settings."},
  {"label": "Library", "screen": "assets/screens/library.png", "desc": "Your whole collection in one place. Browse your library, search tracks, and open any album or playlist."},
  {"label": "Profile", "screen": "assets/screens/profile.png", "desc": "Your profile, listening stats and settings. Sign in with your phone number and one-time code."}
]
$json$,
    updated_at = NOW()
WHERE key = 'preview';
