-- APK is published on the GitHub Release and /downloads/saavan-app.apk redirects to it.
-- Update the FAQ so the website no longer tells users the app is "being finalized".

UPDATE site_content SET value = $json$[
  {"q": "Is Saavan Music free?", "a": "Yes. Saavan Music is free forever and open source under the MIT License, with no subscriptions, paywalls, or user limits."},
  {"q": "Does Saavan show ads or track me?", "a": "No. There are no ads, no analytics, and no third-party accounts. Saavan talks only to your own server."},
  {"q": "How do I install Saavan on Android?", "a": "The Android app v4.3.0 is live. Tap Download APK on this website (or open /downloads/saavan-app.apk) and allow installs from this source when prompted. The APK is the official debug-signed build published on the project's GitHub Release."}
]$json$, updated_at = NOW() WHERE key = 'faq';
