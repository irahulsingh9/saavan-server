-- Repair V13 encoding/JSON issues and align FAQ copy with current APK availability.

UPDATE site_content SET value = $json$
{
  "badge": "Open source · Self-hosted",
  "titleHtml": "Your music. Your<br>server. <span class=\"green\">Your Saavan.</span>",
  "lead": "A free, self-hosted music server and Android app. Stream your own collection without ads, tracking, or third-party accounts.",
  "note": "Free forever · MIT licensed"
}
$json$, updated_at = NOW() WHERE key = 'hero';

UPDATE site_content SET value = $json$[
  {"q": "Is Saavan Music free?", "a": "Yes. Saavan Music is free forever and open source under the MIT License, with no subscriptions, paywalls, or user limits."},
  {"q": "Does Saavan show ads or track me?", "a": "No. There are no ads, no analytics, and no third-party accounts. Saavan talks only to your own server."},
  {"q": "How do I install Saavan on Android?", "a": "Tap Download APK on this page on your Android phone, allow installation from your browser if asked, then install and sign in with your phone number."}
]$json$, updated_at = NOW() WHERE key = 'faq';
