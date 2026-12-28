-- Website content, visit counter and Pro plan data stored on the Saavan server.

CREATE TABLE IF NOT EXISTS site_content (
    key VARCHAR(60) PRIMARY KEY,
    value TEXT NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS site_visits (
    id BIGSERIAL PRIMARY KEY,
    path VARCHAR(200) NOT NULL DEFAULT '/',
    referrer VARCHAR(300),
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_site_visits_created_at ON site_visits(created_at DESC);

CREATE TABLE IF NOT EXISTS pro_tiers (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    price VARCHAR(60) NOT NULL,
    description TEXT,
    sort_order INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS pro_checklist (
    id BIGSERIAL PRIMARY KEY,
    module VARCHAR(160) NOT NULL,
    scope TEXT,
    owner VARCHAR(80),
    stage VARCHAR(60),
    chip VARCHAR(30),
    milestone VARCHAR(60),
    sort_order INT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

INSERT INTO site_content (key, value) VALUES
('hero', $json$
{
  "badge": "Open source · Self-hosted",
  "titleHtml": "Your music.<br>Your server.<br><span class=\"green\">Your Saavan.</span>",
  "lead": "A free, self-hosted music server and Android app. Stream your own collection without ads, tracking, or third-party accounts.",
  "note": "Free forever · MIT licensed"
}$json$),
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
  "app": [
    "Full player screen with play, pause, next, seek and queue",
    "Library, search and playlists",
    "Offline downloads on the phone",
    "Lyrics and album art on the player screen",
    "Smart recommendations from your listening stats"
  ]
}$json$),
('setup', $json$[
  {"title": "Run your server", "text": "Start the Saavan Spring Boot server on your computer or a host you control."},
  {"title": "Add your music", "text": "Put your audio files in the media folder and add the track details."},
  {"title": "Open the app", "text": "Sign in with your phone number and a one-time code, then start listening."}
]$json$),
('preview', $json$[
  {"label": "Home", "screen": "assets/screens/home.png", "desc": "See the Android app's home screen and get a feel for how Saavan organizes your listening. Scroll inside the phone to see more."},
  {"label": "Library", "screen": "assets/screens/library.png", "desc": "Your whole collection in one place. Browse your library, search tracks, and open any album or playlist."},
  {"label": "Profile", "screen": "assets/screens/profile.png", "desc": "Your profile, listening stats and settings. Sign in with your phone number and one-time code."}
]$json$),
('download', $json$
{
  "title": "Get Saavan Music.",
  "lead": "Download the Android app directly from the official Saavan website.",
  "steps": [
    "Download and open the APK on Android.",
    "Allow installation from your browser if prompted.",
    "Open Saavan and sign in with your phone number."
  ]
}$json$),
('devinfo', $json$
{
  "title": "Built by Rahul Singh.",
  "bio": "Rahul designs and maintains the Saavan server and Android app. The project uses Java, Spring Boot, PostgreSQL, Flyway, Scala, and Kotlin."
}$json$),
('faq', $json$[
  {"q": "Is Saavan Music free?", "a": "Yes. Saavan Music is free and open source under the MIT license. You only pay for your own server if you choose to host it online."},
  {"q": "Does Saavan show ads or track me?", "a": "No. There are no ads, no analytics, and no third-party accounts. The app talks only to your own Saavan server."},
  {"q": "How do I install Saavan on Android?", "a": "The Android APK will be available on this website from 31 December 2026, 11:59 PM IST. After that, download it, open it on your phone, allow installation from your browser if asked, then sign in with your phone number."}
]$json$)
ON CONFLICT (key) DO NOTHING;

INSERT INTO pro_tiers (name, price, description, sort_order) VALUES
('Pro Individual', '₹99 / mo', 'Ad-free listening, 320kbps AAC audio, offline downloads & JioTunes', 1),
('Pro Duo', '₹139 / mo', '2 linked accounts with shared Duo Mix & cross-device sync', 2),
('Pro Family (6)', '₹179 / mo', 'Up to 6 family profiles, explicit content filter & shared library', 3),
('Pro Student', '₹49 / mo', 'Verified campus plan via .edu.in & SheerID eligibility check', 4)
ON CONFLICT DO NOTHING;

INSERT INTO pro_checklist (module, scope, owner, stage, chip, milestone, sort_order) VALUES
('UPI AutoPay & Razorpay', 'Recurring mandate creation, webhook retries & GST invoices', 'Payments Eng', 'In Sandbox', 'chip-amber', 'Phase 1', 1),
('Offline DRM & 320kbps', 'Encrypted local download cache & lossless audio tiering', 'Audio Core', 'QA Testing', 'chip-blue', 'Phase 1', 2),
('Promo & Coupon Engine', 'SAAVN50, JIOFEST90 & CAMPUS49 eligibility rules', 'Growth Ops', 'Planned', 'chip-grey', 'Phase 2', 3),
('Apple & Google Play IAP', 'StoreKit 2 & Play Billing v7 server receipt sync', 'Mobile Apps', 'Planned', 'chip-grey', 'Phase 2', 4)
ON CONFLICT DO NOTHING;
