-- Align FAQ copy with current APK availability (APK download blocked until app ready).

UPDATE site_content SET value = $json$[
  {"q": "Is Saavan Music free?", "a": "Yes. Saavan Music is free forever and open source under the MIT License, with no subscriptions, paywalls, or user limits."},
  {"q": "Does Saavan show ads or track me?", "a": "No. There are no ads, no analytics, and no third-party accounts. Saavan talks only to your own server."},
  {"q": "How do I install Saavan on Android?", "a": "The Android app is being finalized for release. The official APK download will open on this website once the signed build is published."}
]$json$, updated_at = NOW() WHERE key = 'faq';
